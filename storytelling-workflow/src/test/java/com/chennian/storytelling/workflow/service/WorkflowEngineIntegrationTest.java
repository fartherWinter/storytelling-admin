package com.chennian.storytelling.workflow.service;

import com.chennian.storytelling.workflow.config.FlowableConfig;
import com.chennian.storytelling.workflow.service.impl.WorkflowServiceImpl;
import com.chennian.storytelling.workflow.service.impl.WorkflowTaskServiceImpl;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.engine.*;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringJUnitConfig(WorkflowEngineIntegrationTest.TestConfig.class)
@TestPropertySource(properties = {
        "flowable.database-schema-update=true",
        "flowable.async-executor-activate=false"
})
class WorkflowEngineIntegrationTest {
    private static final String BPMN = """
            <?xml version="1.0" encoding="UTF-8"?>
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                         xmlns:flowable="http://flowable.org/bpmn" targetNamespace="Tests">
              <process id="approval" name="Approval" isExecutable="true">
                <startEvent id="start"/>
                <sequenceFlow id="f1" sourceRef="start" targetRef="review"/>
                <userTask id="review" name="Review" flowable:assignee="alice"/>
                <sequenceFlow id="f2" sourceRef="review" targetRef="confirm"/>
                <userTask id="confirm" name="Confirm" flowable:assignee="bob"/>
                <sequenceFlow id="f3" sourceRef="confirm" targetRef="end"/>
                <endEvent id="end"/>
              </process>
            </definitions>
            """;

    @Configuration
    @EnableTransactionManagement
    @Import({FlowableConfig.class, WorkflowServiceImpl.class, WorkflowTaskServiceImpl.class})
    static class TestConfig {
        @Bean
        DataSource dataSource() {
            return new EmbeddedDatabaseBuilder().generateUniqueName(true).setType(EmbeddedDatabaseType.H2).build();
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }
    }

    @Autowired
    private WorkflowService workflowService;
    @Autowired
    private WorkflowTaskService workflowTaskService;
    @Autowired
    private RepositoryService repositoryService;
    @Autowired
    private TaskService taskService;
    @Autowired
    private HistoryService historyService;
    @Autowired
    private RuntimeService runtimeService;

    @AfterEach
    void cleanUp() {
        for (Deployment deployment : repositoryService.createDeploymentQuery().list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    private ProcessInstance startProcess() {
        workflowService.deployProcess("Approval", "approval.bpmn20.xml",
                new ByteArrayInputStream(BPMN.getBytes(StandardCharsets.UTF_8)));
        return workflowService.startProcess("approval", "order-1", Map.of("amount", 5), "alice");
    }

    @Test
    void deployStartApproveCompleteAndReadHistory() {
        ProcessInstance instance = startProcess();
        assertEquals("alice", workflowService.getProcessInstance(instance.getId()).getStartUserId());
        Task review = workflowTaskService.getTaskList("alice", "approval", "active", 0, 10).get(0);
        Map<String, Object> variables = Map.of("amount", 8);
        workflowService.approveTask(review.getId(), true, "Approved", variables, "alice");
        assertEquals(8, variables.get("amount"));
        assertFalse(variables.containsKey("approved"));
        assertEquals(true, runtimeService.getVariable(instance.getId(), "approved"));
        assertEquals("alice", taskService.getTaskComments(review.getId()).get(0).getUserId());
        assertEquals("Approved", taskService.getTaskComments(review.getId()).get(0).getFullMessage());

        Task confirm = workflowTaskService.getTaskList("bob", "approval", "active", 0, 10).get(0);
        workflowTaskService.completeTask(confirm.getId(), null, "bob", "Confirmed");
        assertNotNull(historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(instance.getId()).finished().singleResult());
        assertEquals(2, workflowService.getProcessHistory(instance.getId()).size());
        assertEquals(1, workflowTaskService.getHistoryTasks("alice", instance.getId(), 0, 10).size());
        assertEquals("bob", taskService.getTaskComments(confirm.getId()).get(0).getUserId());
    }

    @Test
    void deploymentPreservesCategoryAndTenant() {
        Deployment deployment = workflowService.deployProcess("Approval", "approval.bpmn20.xml",
                new ByteArrayInputStream(BPMN.getBytes(StandardCharsets.UTF_8)), "finance", "tenant-a");
        Deployment stored = repositoryService.createDeploymentQuery().deploymentId(deployment.getId()).singleResult();
        assertEquals("finance", stored.getCategory());
        assertEquals("tenant-a", stored.getTenantId());
    }

    @Test
    void suspensionFiltersAreAppliedToInstancesAndTasks() {
        ProcessInstance instance = startProcess();
        workflowService.suspendProcessInstance(instance.getId());
        assertEquals(0, workflowService.searchProcessInstances("approval", null, null, "active", 0, 10).size());
        assertEquals(1, workflowService.searchProcessInstances("approval", null, null, "suspended", 0, 10).size());
        assertEquals(0, workflowTaskService.getTaskList("alice", "approval", "active", 0, 10).size());
        assertEquals(1, workflowTaskService.getTaskList("alice", "approval", "suspended", 0, 10).size());
        workflowService.activateProcessInstance(instance.getId());
        assertEquals(1, workflowTaskService.getTaskList("alice", "approval", "active", 0, 10).size());
        assertThrows(IllegalArgumentException.class,
                () -> workflowService.searchProcessInstances(null, null, null, "finished", 0, 10));
        assertThrows(IllegalArgumentException.class,
                () -> workflowTaskService.getTaskList("alice", null, "finished", 0, 10));
    }

    @Test
    void batchFailureRollsBackCompletedTasksAndComments() {
        startProcess();
        Task review = workflowTaskService.getTaskList("alice", 0, 10).get(0);
        assertThrows(FlowableException.class, () -> workflowTaskService.batchCompleteTask(
                List.of(review.getId(), "missing-task"), null, "alice", "Batch approval"));
        assertNotNull(taskService.createTaskQuery().taskId(review.getId()).singleResult());
        assertTrue(taskService.getTaskComments(review.getId()).isEmpty());
        assertEquals(0, taskService.createTaskQuery().taskDefinitionKey("confirm").count());
        assertThrows(IllegalArgumentException.class,
                () -> workflowTaskService.batchCompleteTask(List.of(), null, "alice", null));
    }

    @Test
    void returningTaskActuallyMovesExecutionToTargetActivity() {
        startProcess();
        Task review = workflowTaskService.getTaskList("alice", 0, 10).get(0);
        workflowTaskService.completeTask(review.getId(), null, "alice");
        Task confirm = workflowTaskService.getTaskList("bob", 0, 10).get(0);
        workflowTaskService.returnTask(confirm.getId(), "review", "Needs revision", "bob");
        assertEquals(0, taskService.createTaskQuery().taskDefinitionKey("confirm").count());
        assertEquals(1, taskService.createTaskQuery().taskDefinitionKey("review").count());
        assertEquals("Needs revision", runtimeService.getVariable(confirm.getProcessInstanceId(), "returnReason"));
    }

    @Test
    void missingObjectsThrowNotFoundInsteadOfReturningNull() {
        assertThrows(FlowableObjectNotFoundException.class, () -> workflowService.getProcessInstance("missing"));
        assertThrows(FlowableObjectNotFoundException.class, () -> workflowTaskService.getTaskDetail("missing"));
    }

    @Test
    void transferReasonIsStoredWithTheActingUser() {
        startProcess();
        Task review = workflowTaskService.getTaskList("alice", 0, 10).get(0);
        workflowTaskService.transferTask(review.getId(), "carol", "alice", "On leave");
        assertEquals("carol", workflowTaskService.getTaskDetail(review.getId()).getAssignee());
        assertEquals("alice", taskService.getTaskComments(review.getId()).get(0).getUserId());
        assertTrue(taskService.getTaskComments(review.getId()).get(0).getFullMessage().contains("On leave"));
    }

    @Test
    void statisticsHonorProcessDefinitionFilter() {
        startProcess();
        assertEquals(1L, workflowTaskService.getTaskStatistics("alice", "approval").get("todoCount"));
        assertEquals(0L, workflowTaskService.getTaskStatistics("alice", "another-process").get("todoCount"));
    }
}
