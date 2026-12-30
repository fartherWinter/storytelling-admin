package com.chennian.storytelling.workflow.service;

import com.chennian.storytelling.workflow.exception.WorkflowException.PermissionException;
import com.chennian.storytelling.workflow.exception.WorkflowException.ResourceNotFoundException;
import com.chennian.storytelling.workflow.service.impl.ApprovalService;
import com.chennian.storytelling.workflow.service.impl.TransferApproval;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.chennian.storytelling.workflow.service.impl.ApprovalService.Assignment;
import com.chennian.storytelling.workflow.service.impl.ApprovalService.Decision;
import com.chennian.storytelling.workflow.service.impl.ApprovalService.Submission;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.core.authority.AuthorityUtils.createAuthorityList;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:approvals;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "logging.level.root=WARN", "logging.file.name=target/workflow-test.log"
})
@ActiveProfiles("acceptance")
@AutoConfigureMockMvc
// Flowable creates H2-specific IDENTITY columns before the MySQL migration is applied.
@Sql(statements = "SET MODE MySQL")
@Sql("file:../dev/database/V007__workflow.sql")
@Sql("file:../dev/database/V014__workflow_transfers.sql")
class ApprovalIntegrationTest {
    @Autowired TransferApproval transfers;
    @Autowired ApprovalService approvals;
    @Autowired WorkflowService workflow;
    @Autowired WorkflowFormService forms;
    @Autowired MockMvc mvc;

    @Test
    void transferRequiresAnIndependentReviewerAndOnlyOneDecision() {
        String id = java.util.UUID.randomUUID().toString();
        var plan = new ObjectMapper().createObjectNode().put("id", id).put("ownerId", 1)
                .put("state", "SUBMITTED").put("quantity", 30);
        var submitted = transfers.submit(id, "1", plan);
        assertEquals(submitted.instanceId(), transfers.submit(id, "1", plan).instanceId());
        assertTrue(transfers.inbox("1").stream().noneMatch(row -> row.id().equals(id)));
        assertThrows(PermissionException.class, () -> transfers.decide(id, "1", true, null));
        assertThrows(PermissionException.class, () -> transfers.status(id, "3"));
        assertEquals("APPROVED", transfers.decide(id, "2", true, null).state());
        assertThrows(IllegalArgumentException.class, () -> transfers.decide(id, "3", false, "拒绝"));
        assertEquals("2", transfers.status(id, "1").reviewer());
        String next = java.util.UUID.randomUUID().toString();
        transfers.submit(next, "1", plan.put("id", next));
        assertThrows(IllegalArgumentException.class, () -> transfers.decide(next, "2", false, ""));
        assertEquals("REJECTED", transfers.decide(next, "2", false, "库存变更").state());
    }

    @Test
    void anonymousAndUnprivilegedRequestsDoNotReachEngine() throws Exception {
        mvc.perform(get("/workflow/approval/list")).andExpect(status().isUnauthorized());
        mvc.perform(post("/workflow/approval/deploy").with(user("2"))).andExpect(status().isForbidden());
        mvc.perform(post("/workflow/task/1/complete").with(user("2"))).andExpect(status().isForbidden());
    }

    @Test
    void engineManagementDoesNotSkipAssignmentsOrFormRevisions() throws Exception {
        approvals.deploy("1");
        var item = approvals.start(new Submission("差旅", "拜访客户", "2", "3"), "1");
        var admin = user("1").authorities(createAuthorityList("workflow:admin"));
        mvc.perform(post("/workflow/task/approve").param("taskId", item.taskId()).param("userId", "1")
                .with(admin)).andExpect(status().isForbidden());
        mvc.perform(delete("/workflow/form/data/{id}", item.formId()).param("userId", "1")
                .with(admin)).andExpect(status().isForbidden());
        assertEquals("REVIEW", approvals.get(item.instanceId(), "1", false).status());
    }

    @Test
    void dynamicFormsRoundTripOptionsDefinitionsPermissionsAndRevisions() {
        String template = forms.createFormTemplate(Map.of("name", "采购",
                "fields", List.of(Map.of("name", "amount", "required", true))), "1");
        forms.setFormPermissions(template, Map.of("edit", List.of("2")), "1");
        assertEquals(List.of("2"), forms.getFormPermissions(template, "1").get("edit"));
        forms.saveFormFieldOptions("unit", List.of(Map.of("value", "元")), "1");
        assertEquals("元", forms.getFormFieldOptions("unit").get(0).get("value"));
        forms.createOrUpdateFormDefinition(Map.of("processDefinitionKey", "purchase", "formType", "start", "templateId", template), "1");
        assertEquals(template, forms.getStartFormTemplate("purchase").get("id"));
        assertThrows(IllegalArgumentException.class, () -> forms.saveFormData(template, Map.of(), "1"));
        String form = forms.saveFormData(template, Map.of("amount", 100), "1");
        forms.updateFormData(form, Map.of("amount", 120), "2");
        assertEquals(100, forms.getFormDataHistory(form).get(0).get("amount"));
        assertEquals(120, forms.getFormData(form).get("amount"));
        assertEquals(1L, forms.getFormStatistics(template).get("totalCount"));
    }

    @Test
    void revisionReentersFirstStageAndPreservesOriginalAndHistory() throws Exception {
        assertEquals(approvals.deploy("1").get("deploymentId"), approvals.deploy("1").get("deploymentId"));
        var review = approvals.start(new Submission("采购", "原申请", "2", "3"), "1");
        assertEquals("REVIEW", review.status());
        assertThrows(PermissionException.class, () -> approvals.get(review.instanceId(), "4", false));
        assertThrows(PermissionException.class, () -> approvals.decide(review.taskId(), "1", new Decision(true, "")));
        assertTrue(approvals.list("2", false).stream().anyMatch(item -> item.taskId().equals(review.taskId())));
        var confirm = approvals.decide(review.taskId(), "2", new Decision(true, "初审通过"));
        assertEquals("CONFIRM", confirm.status());
        var revision = approvals.decide(confirm.taskId(), "3", new Decision(false, "请补充明细"));
        assertEquals("REJECTED", revision.status());
        assertEquals("1", revision.assignee());
        var edited = approvals.resubmit(revision.taskId(), "1", new Submission("采购", "修改后", null, null));
        assertEquals("2", edited.assignee());
        assertEquals(2, edited.revisions().size());
        assertEquals("原申请", edited.revisions().get(0).get("reason"));
        assertEquals("修改后", edited.form().get("reason"));
        var finalReview = approvals.decide(edited.taskId(), "2", new Decision(true, "明细已补充"));
        var done = approvals.decide(finalReview.taskId(), "3", new Decision(true, "通过"));
        assertEquals("APPROVED", done.status());
        assertNull(done.taskId());
        assertEquals(6, done.history().size());
        try (var image = workflow.getProcessDiagram(done.instanceId())) {
            assertNotNull(javax.imageio.ImageIO.read(image));
        }
        assertThrows(ResourceNotFoundException.class, () -> approvals.decide(finalReview.taskId(), "3", new Decision(true, "")));
    }

    @Test
    void pauseResumeTransferAndDelegationRetainTheActualOwner() {
        approvals.deploy("1");
        var initial = approvals.start(new Submission("出差", "拜访客户", "2", "3"), "1");
        assertTrue(approvals.suspend(initial.instanceId(), "1", true).suspended());
        assertThrows(IllegalArgumentException.class, () -> approvals.decide(initial.taskId(), "2", new Decision(true, "")));
        assertFalse(approvals.suspend(initial.instanceId(), "1", false).suspended());
        var delegated = approvals.assign(initial.taskId(), "2", new Assignment("4", "征求意见"), true);
        assertTrue(delegated.delegated());
        var resolved = approvals.decide(delegated.taskId(), "4", new Decision(true, "无异议"));
        assertEquals("2", resolved.assignee());
        assertFalse(resolved.delegated());
        var transferred = approvals.assign(resolved.taskId(), "2", new Assignment("5", "代办"), false);
        assertEquals("5", transferred.assignee());
        assertThrows(PermissionException.class, () -> approvals.decide(transferred.taskId(), "2", new Decision(true, "")));
        assertEquals("CONFIRM", approvals.decide(transferred.taskId(), "5", new Decision(true, "")).status());
    }
}
