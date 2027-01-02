package com.chennian.storytelling.workflow.service.impl;

import com.chennian.storytelling.workflow.service.WorkflowTaskService;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.*;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.task.api.TaskQuery;
import org.flowable.task.api.history.HistoricTaskInstanceQuery;
import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 工作流任务服务实现类
 *
 * @author chennian
 */
@Slf4j
@Service
@Transactional
public class WorkflowTaskServiceImpl implements WorkflowTaskService {

    private static final String REMINDER_TIME_VARIABLE = "workflowReminderTime";
    private static final String REMINDER_MESSAGE_VARIABLE = "workflowReminderMessage";

    @Autowired
    private TaskService taskService;

    @Autowired
    private HistoryService historyService;

    @Autowired
    private RuntimeService runtimeService;

    @Autowired
    private IdentityService identityService;

    @Override
    public List<Task> getTaskList(String assignee, String processDefinitionKey, String businessKey,
                                 String taskName, Date startTime, Date endTime,
                                 int firstResult, int maxResults) {
        var query = taskService.createTaskQuery();
        
        if (assignee != null && !assignee.trim().isEmpty()) {
            query.taskAssignee(assignee);
        }
        
        if (processDefinitionKey != null && !processDefinitionKey.trim().isEmpty()) {
            query.processDefinitionKey(processDefinitionKey);
        }
        
        if (businessKey != null && !businessKey.trim().isEmpty()) {
            query.processInstanceBusinessKey(businessKey);
        }
        
        if (taskName != null && !taskName.trim().isEmpty()) {
            query.taskNameLike("%" + taskName + "%");
        }
        
        if (startTime != null) {
            query.taskCreatedAfter(startTime);
        }
        
        if (endTime != null) {
            query.taskCreatedBefore(endTime);
        }
        
        return query.active()
                .orderByTaskCreateTime()
                .desc()
                .listPage(firstResult, maxResults);
    }

    @Override
    public List<Task> getTaskList(String assignee, int firstResult, int maxResults) {
        return getTaskList(assignee, null, null, firstResult, maxResults);
    }

    @Override
    public List<Task> getTaskList(String assignee, String processDefinitionKey, String state, int firstResult, int maxResults) {
        TaskQuery query = taskQuery(assignee, processDefinitionKey);
        if (state == null || state.isBlank() || "active".equals(state)) {
            query.active();
        } else if ("suspended".equals(state)) {
            query.suspended();
        } else {
            throw new IllegalArgumentException("Unsupported runtime task state: " + state);
        }
        return query
                .orderByTaskCreateTime()
                .desc()
                .listPage(firstResult, maxResults);
    }

    @Override
    public Task getTaskDetail(String taskId) {
        Task task = taskService.createTaskQuery()
                .taskId(taskId)
                .singleResult();
        if (task == null) {
            throw new FlowableObjectNotFoundException("Task not found: " + taskId, Task.class);
        }
        return task;
    }

    @Override
    public void setTaskPriority(String taskId, int priority) {
        taskService.setPriority(taskId, priority);
    }

    @Override
    public void claimTask(String taskId, String userId) {
        taskService.claim(taskId, userId);
    }

    @Override
    public void completeTask(String taskId, Map<String, Object> variables, String userId) {
        completeTask(taskId, variables, userId, null);
    }

    @Override
    public void completeTask(String taskId, Map<String, Object> variables, String userId, String comment) {
        identityService.setAuthenticatedUserId(userId);
        try {
            if (comment != null && !comment.isBlank()) {
                Task task = getTaskDetail(taskId);
                taskService.addComment(taskId, task.getProcessInstanceId(), comment);
            }
            if (variables != null && !variables.isEmpty()) {
                taskService.complete(taskId, variables);
            } else {
                taskService.complete(taskId);
            }
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }

    @Override
    public void transferTask(String taskId, String targetUserId, String userId) {
        transferTask(taskId, targetUserId, userId, null);
    }

    @Override
    public void transferTask(String taskId, String targetUserId, String userId, String reason) {
        if (userId != null) {
            identityService.setAuthenticatedUserId(userId);
        }
        try {
            taskService.setAssignee(taskId, targetUserId);
            
            // 添加转办记录
            Task task = getTaskDetail(taskId);
            if (task != null) {
                String comment = String.format("任务已转办给用户: %s", targetUserId);
                if (reason != null && !reason.isBlank()) {
                    comment += ", " + reason;
                }
                taskService.addComment(taskId, task.getProcessInstanceId(), comment);
            }
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }

    @Override
    public void delegateTask(String taskId, String targetUserId, String userId) {
        delegateTask(taskId, targetUserId, userId, null);
    }

    @Override
    public void delegateTask(String taskId, String targetUserId, String userId, String reason) {
        if (userId != null) {
            identityService.setAuthenticatedUserId(userId);
        }
        try {
            taskService.delegateTask(taskId, targetUserId);
            
            // 添加委派记录
            Task task = getTaskDetail(taskId);
            if (task != null) {
                String comment = String.format("任务已委派给用户: %s", targetUserId);
                if (reason != null && !reason.isBlank()) {
                    comment += ", " + reason;
                }
                taskService.addComment(taskId, task.getProcessInstanceId(), comment);
            }
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }

    @Override
    public void returnTask(String taskId, String targetActivityId, String reason, String userId) {
        if (userId != null) {
            identityService.setAuthenticatedUserId(userId);
        }
        try {
            Task task = getTaskDetail(taskId);
            if (task != null) {
                // 添加退回记录
                String comment = String.format("任务已退回到活动: %s, 原因: %s", targetActivityId, reason);
                taskService.addComment(taskId, task.getProcessInstanceId(), comment);
                
                // 设置退回变量
                Map<String, Object> variables = new HashMap<>();
                variables.put("returned", true);
                variables.put("returnReason", reason);
                variables.put("returnTargetActivity", targetActivityId);
                
                runtimeService.setVariables(task.getProcessInstanceId(), variables);
                runtimeService.createChangeActivityStateBuilder()
                        .processInstanceId(task.getProcessInstanceId())
                        .moveActivityIdTo(task.getTaskDefinitionKey(), targetActivityId)
                        .changeState();
            }
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }

    @Override
    public Map<String, Object> getTaskStatistics(String assignee) {
        return getTaskStatistics(assignee, null);
    }

    @Override
    public Map<String, Object> getTaskStatistics(String assignee, String processDefinitionKey) {
        if (assignee == null || assignee.isBlank()) {
            throw new IllegalArgumentException("userId is required for task statistics");
        }
        Map<String, Object> statistics = new HashMap<>();
        
        // 待办任务数量
        long todoCount = taskQuery(assignee, processDefinitionKey)
                .active()
                .count();
        statistics.put("todoCount", todoCount);
        
        // 已完成任务数量
        long completedCount = historicTaskQuery(assignee, processDefinitionKey)
                .finished()
                .count();
        statistics.put("completedCount", completedCount);
        
        // 候选任务数量
        long candidateCount = taskQuery(null, processDefinitionKey)
                .taskCandidateUser(assignee)
                .active()
                .count();
        statistics.put("candidateCount", candidateCount);
        
        // 超期任务数量
        long overdueCount = taskQuery(assignee, processDefinitionKey)
                .taskDueBefore(new Date())
                .active()
                .count();
        statistics.put("overdueCount", overdueCount);
        
        return statistics;
    }

    private TaskQuery taskQuery(String assignee, String processDefinitionKey) {
        TaskQuery query = taskService.createTaskQuery();
        if (assignee != null && !assignee.isBlank()) {
            query.taskAssignee(assignee);
        }
        if (processDefinitionKey != null && !processDefinitionKey.isBlank()) {
            query.processDefinitionKey(processDefinitionKey);
        }
        return query;
    }

    private HistoricTaskInstanceQuery historicTaskQuery(String assignee, String processDefinitionKey) {
        HistoricTaskInstanceQuery query = historyService.createHistoricTaskInstanceQuery();
        if (assignee != null && !assignee.isBlank()) {
            query.taskAssignee(assignee);
        }
        if (processDefinitionKey != null && !processDefinitionKey.isBlank()) {
            query.processDefinitionKey(processDefinitionKey);
        }
        return query;
    }

    @Override
    public List<HistoricTaskInstance> getHistoryTasks(String assignee, String processInstanceId, int firstResult, int maxResults) {
        HistoricTaskInstanceQuery query = historicTaskQuery(assignee, null);
        if (processInstanceId != null && !processInstanceId.isBlank()) {
            query.processInstanceId(processInstanceId);
        }
        return query.finished().orderByHistoricTaskInstanceEndTime().desc().listPage(firstResult, maxResults);
    }

    @Override
    public List<HistoricTaskInstance> getHistoricTaskList(String assignee, String processDefinitionKey, String businessKey,
                                                         String taskName, Date startTime, Date endTime,
                                                         int firstResult, int maxResults) {
        var query = historyService.createHistoricTaskInstanceQuery();
        
        if (assignee != null && !assignee.trim().isEmpty()) {
            query.taskAssignee(assignee);
        }
        
        if (processDefinitionKey != null && !processDefinitionKey.trim().isEmpty()) {
            query.processDefinitionKey(processDefinitionKey);
        }
        
        if (businessKey != null && !businessKey.trim().isEmpty()) {
            query.processInstanceBusinessKey(businessKey);
        }
        
        if (taskName != null && !taskName.trim().isEmpty()) {
            query.taskNameLike("%" + taskName + "%");
        }
        
        if (startTime != null) {
            query.taskCreatedAfter(startTime);
        }
        
        if (endTime != null) {
            query.taskCreatedBefore(endTime);
        }
        
        return query.finished()
                .orderByHistoricTaskInstanceEndTime()
                .desc()
                .listPage(firstResult, maxResults);
    }

    @Override
    public Map<String, Object> getTaskVariables(String taskId) {
        return taskService.getVariables(taskId);
    }

    @Override
    public void setTaskVariables(String taskId, Map<String, Object> variables) {
        taskService.setVariables(taskId, variables);
    }

    @Override
    public void addTaskComment(String taskId, String processInstanceId, String message, String userId) {
        if (userId != null) {
            identityService.setAuthenticatedUserId(userId);
        }
        try {
            taskService.addComment(taskId, processInstanceId, message);
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }

    @Override
    public List<Map<String, Object>> getTaskComments(String taskId) {
        var comments = taskService.getTaskComments(taskId);
        List<Map<String, Object>> result = new ArrayList<>();
        
        comments.forEach(comment -> {
            Map<String, Object> commentMap = new HashMap<>();
            commentMap.put("id", comment.getId());
            commentMap.put("userId", comment.getUserId());
            commentMap.put("message", comment.getFullMessage());
            commentMap.put("time", comment.getTime());
            result.add(commentMap);
        });
        
        return result;
    }

    @Override
    public void setTaskDueDate(String taskId, Date dueDate) {
        taskService.setDueDate(taskId, dueDate);
    }

    @Override
    public List<Task> getCandidateTaskList(String candidateUser, List<String> candidateGroups, int firstResult, int maxResults) {
        var query = taskService.createTaskQuery().active();
        
        if (candidateUser != null && !candidateUser.trim().isEmpty()) {
            query.taskCandidateUser(candidateUser);
        }
        
        if (candidateGroups != null && !candidateGroups.isEmpty()) {
            query.taskCandidateGroupIn(candidateGroups);
        }
        
        return query.orderByTaskCreateTime()
                .desc()
                .listPage(firstResult, maxResults);
    }

    @Override
    public void batchCompleteTask(List<String> taskIds, Map<String, Object> variables, String userId) {
        batchCompleteTask(taskIds, variables, userId, null);
    }

    @Override
    public void batchCompleteTask(List<String> taskIds, Map<String, Object> variables, String userId, String comment) {
        if (taskIds == null || taskIds.isEmpty()) {
            throw new IllegalArgumentException("taskIds must not be empty");
        }
        for (String taskId : taskIds) {
            completeTask(taskId, variables, userId, comment);
        }
    }

    @Override
    public Map<String, Object> getTaskFormData(String taskId) {
        // 获取任务表单数据，这里可以根据实际需求实现
        Map<String, Object> formData = new HashMap<>();
        
        // 获取任务变量作为表单数据
        Map<String, Object> variables = getTaskVariables(taskId);
        formData.putAll(variables);
        
        return formData;
    }

    @Override
    public void submitTaskForm(String taskId, Map<String, Object> formData, String userId) {
        completeTask(taskId, formData, userId);
    }

    @Override
    public List<Map<String, Object>> getTaskApprovalHistory(String processInstanceId) {
        var historicTasks = historyService.createHistoricTaskInstanceQuery()
                .processInstanceId(processInstanceId)
                .finished()
                .orderByHistoricTaskInstanceEndTime()
                .asc()
                .list();
        
        List<Map<String, Object>> approvalHistory = new ArrayList<>();
        
        for (HistoricTaskInstance task : historicTasks) {
            Map<String, Object> approval = new HashMap<>();
            approval.put("taskId", task.getId());
            approval.put("taskName", task.getName());
            approval.put("assignee", task.getAssignee());
            approval.put("startTime", task.getStartTime());
            approval.put("endTime", task.getEndTime());
            approval.put("duration", task.getDurationInMillis());
            
            // 获取任务评论
            var comments = taskService.getTaskComments(task.getId());
            if (!comments.isEmpty()) {
                approval.put("comment", comments.get(comments.size() - 1).getFullMessage());
            }
            
            approvalHistory.add(approval);
        }
        
        return approvalHistory;
    }

    @Override
    public void setTaskReminder(String taskId, Date reminderTime, String reminderMessage) {
        if (taskId == null || taskId.isBlank()) {
            throw new IllegalArgumentException("taskId must not be blank");
        }
        if (reminderTime == null) {
            throw new IllegalArgumentException("reminderTime must not be null");
        }
        if (reminderTime.before(new Date())) {
            throw new IllegalArgumentException("reminderTime must be in the future");
        }
        ensureTaskExists(taskId);
        taskService.setVariableLocal(taskId, REMINDER_TIME_VARIABLE, reminderTime);
        taskService.setVariableLocal(taskId, REMINDER_MESSAGE_VARIABLE,
                reminderMessage == null ? "" : reminderMessage);
    }

    @Override
    public void cancelTaskReminder(String taskId) {
        ensureTaskExists(taskId);
        taskService.removeVariableLocal(taskId, REMINDER_TIME_VARIABLE);
        taskService.removeVariableLocal(taskId, REMINDER_MESSAGE_VARIABLE);
    }

    private void ensureTaskExists(String taskId) {
        if (taskService.createTaskQuery().taskId(taskId).singleResult() == null) {
            throw new FlowableObjectNotFoundException("Task not found: " + taskId, Task.class);
        }
    }

}
