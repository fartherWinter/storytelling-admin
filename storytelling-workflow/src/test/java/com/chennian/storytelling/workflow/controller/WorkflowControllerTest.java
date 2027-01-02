package com.chennian.storytelling.workflow.controller;

import com.chennian.storytelling.workflow.exception.GlobalExceptionHandler;
import com.chennian.storytelling.workflow.service.WorkflowFormService;
import com.chennian.storytelling.workflow.service.WorkflowService;
import com.chennian.storytelling.workflow.service.WorkflowTaskService;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class WorkflowControllerTest {
    @Mock
    private WorkflowService workflowService;
    @Mock
    private WorkflowTaskService workflowTaskService;
    @Mock
    private WorkflowFormService workflowFormService;
    @InjectMocks
    private WorkflowController workflowController;
    @InjectMocks
    private WorkflowTaskController taskController;
    @InjectMocks
    private WorkflowFormController formController;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(workflowController, taskController, formController)
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void startsProcessAndReturnsItsId() throws Exception {
        ProcessInstance instance = mock(ProcessInstance.class);
        when(instance.getId()).thenReturn("instance-1");
        when(workflowService.startProcess(eq("leave"), eq("order-1"), anyMap(), eq("alice"))).thenReturn(instance);

        mvc.perform(post("/workflow/start").param("processDefinitionKey", "leave")
                        .param("businessKey", "order-1").param("userId", "alice")
                        .contentType("application/json").content("{\"amount\":5}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("instance-1"));
        verify(workflowService).startProcess("leave", "order-1", Map.of("amount", 5), "alice");
    }

    @Test
    void engineErrorsAreBadRequests() throws Exception {
        when(workflowService.startProcess(anyString(), isNull(), isNull(), anyString()))
                .thenThrow(new FlowableException("Invalid process"));
        mvc.perform(post("/workflow/start").param("processDefinitionKey", "missing").param("userId", "alice"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FLOWABLE_ERROR"));
    }

    @Test
    void missingInstancesAreNotFound() throws Exception {
        when(workflowService.getProcessInstance("missing"))
                .thenThrow(new FlowableObjectNotFoundException("missing"));
        mvc.perform(get("/workflow/instance/missing")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void unexpectedFailuresAreNotSuccessfulHttpResponses() throws Exception {
        when(workflowTaskService.getTaskDetail("broken")).thenThrow(new IllegalStateException("offline"));
        mvc.perform(get("/workflow/task/broken")).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void taskListPreservesFiltersAndConvertsEngineObjects() throws Exception {
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("task-1");
        when(workflowTaskService.getTaskList("alice", "leave", "suspended", 10, 10)).thenReturn(List.of(task));
        mvc.perform(get("/workflow/task/list").param("userId", "alice").param("processDefinitionKey", "leave")
                        .param("taskState", "suspended").param("pageNum", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value("task-1"));
    }

    @Test
    void rejectsInvalidPaginationBeforeCallingService() throws Exception {
        for (String page : List.of("0", "-1", "2147483647", "abc")) {
            mvc.perform(get("/workflow/task/list").param("pageNum", page))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/workflow/form/template/list").param("pageSize", "1001"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(workflowTaskService, workflowFormService);
    }

    @Test
    void missingRequiredParametersAreBadRequests() throws Exception {
        mvc.perform(post("/workflow/start")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void rejectionPreservesVariablesAndDecision() throws Exception {
        mvc.perform(post("/workflow/task/reject").param("taskId", "task-1").param("userId", "alice")
                        .param("reason", "Rejected").contentType("application/json").content("{\"amount\":5}"))
                .andExpect(status().isOk());
        verify(workflowService).approveTask("task-1", false, "Rejected", Map.of("amount", 5), "alice");
    }

    @Test
    void sharedTaskRouteIsRegisteredOnlyOnceAndPreservesTransferReason() throws Exception {
        mvc.perform(post("/workflow/task/task-1/transfer").param("transferUserId", "bob")
                        .param("userId", "alice").param("reason", "On leave"))
                .andExpect(status().isOk());
        verify(workflowTaskService).transferTask("task-1", "bob", "alice", "On leave");
    }

    @Test
    void returnDoesNotSwapReasonAndUserId() throws Exception {
        mvc.perform(post("/workflow/task/task-1/return").param("targetActivityId", "review")
                        .param("userId", "alice").param("reason", "Please revise"))
                .andExpect(status().isOk());
        verify(workflowTaskService).returnTask("task-1", "review", "Please revise", "alice");
    }

    @Test
    void savingFormDoesNotCompleteTask() throws Exception {
        mvc.perform(post("/workflow/task/task-1/form").param("userId", "alice")
                        .contentType("application/json").content("{\"amount\":5}"))
                .andExpect(status().isOk());
        verify(workflowTaskService).setTaskVariables("task-1", Map.of("amount", 5));
        verifyNoMoreInteractions(workflowTaskService);
    }

    @Test
    void historyUsesProcessInstanceIdInsteadOfTaskId() throws Exception {
        Task task = mock(Task.class);
        when(task.getProcessInstanceId()).thenReturn("instance-1");
        when(workflowTaskService.getTaskDetail("task-1")).thenReturn(task);
        when(workflowTaskService.getTaskApprovalHistory("instance-1")).thenReturn(List.of());
        mvc.perform(get("/workflow/task/task-1/approval/history")).andExpect(status().isOk());
        verify(workflowTaskService).getTaskApprovalHistory("instance-1");
    }

    @Test
    void stringExportsAreResponseDataNotMessages() throws Exception {
        when(workflowFormService.exportFormTemplate("template-1")).thenReturn("{\"name\":\"Leave\"}");
        mvc.perform(get("/workflow/form/template/template-1/export")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("{\"name\":\"Leave\"}"));
    }

    @Test
    void resourceDownloadsWriteContentAndCloseInputStream() throws Exception {
        byte[] bytes = "<definitions/>".getBytes(StandardCharsets.UTF_8);
        ByteArrayInputStream stream = spy(new ByteArrayInputStream(bytes));
        when(workflowService.getProcessDefinitionResource("definition-1", "leave.bpmn20.xml")).thenReturn(stream);
        mvc.perform(get("/workflow/definition/definition-1/resource").param("resourceName", "leave.bpmn20.xml"))
                .andExpect(status().isOk()).andExpect(content().bytes(bytes))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")));
        verify(stream).close();
    }

    @Test
    void remindersCanBeCreatedAndCancelled() throws Exception {
        mvc.perform(post("/workflow/task/task-1/reminder")
                        .param("reminderTime", "2099-01-01T00:00:00Z")
                        .param("reminderType", "Review before SLA")
                        .param("userId", "alice"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        verify(workflowTaskService).setTaskReminder(eq("task-1"), any(Date.class), eq("Review before SLA"));

        mvc.perform(delete("/workflow/task/task-1/reminder").param("userId", "alice"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        verify(workflowTaskService).cancelTaskReminder("task-1");
    }
}
