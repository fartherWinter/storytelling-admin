package com.chennian.storytelling.workflow.service.impl;

import com.chennian.storytelling.workflow.service.WorkflowService;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.*;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 工作流服务实现类
 *
 * @author chennian
 */
@Slf4j
@Service
@Transactional
public class WorkflowServiceImpl implements WorkflowService {

    @Autowired
    private RepositoryService repositoryService;

    @Autowired
    private RuntimeService runtimeService;

    @Autowired
    private TaskService taskService;

    @Autowired
    private HistoryService historyService;

    @Autowired
    private ManagementService managementService;

    @Autowired
    private IdentityService identityService;

    @Autowired
    private ProcessEngine engine;

    @Override
    public Deployment deployProcess(String name, MultipartFile file) {
        try (InputStream inputStream = file.getInputStream()) {
            return deployProcess(name, file.getOriginalFilename(), inputStream);
        } catch (IOException e) {
            log.error("部署流程失败: {}", e.getMessage(), e);
            throw new RuntimeException("部署流程失败: " + e.getMessage());
        }
    }

    @Override
    public Deployment deployProcess(String name, String resourceName, InputStream inputStream) {
        return deployProcess(name, resourceName, inputStream, null, null);
    }

    @Override
    public Deployment deployProcess(String name, String resourceName, InputStream inputStream, String category, String tenantId) {
        var builder = repositoryService.createDeployment()
                .name(name)
                .addInputStream(resourceName, inputStream);
        if (category != null) {
            builder.category(category);
        }
        if (tenantId != null) {
            builder.tenantId(tenantId);
        }
        return builder.deploy();
    }

    @Override
    public ProcessInstance startProcess(String processDefinitionKey, String businessKey, Map<String, Object> variables, String startUserId) {
        if (startUserId != null) {
            identityService.setAuthenticatedUserId(startUserId);
        }
        try {
            return runtimeService.startProcessInstanceByKey(processDefinitionKey, businessKey, variables);
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }

    @Override
    public ProcessInstance startProcess(String processDefinitionKey, String businessKey, Map<String, Object> variables) {
        return runtimeService.startProcessInstanceByKey(processDefinitionKey, businessKey, variables);
    }

    @Override
    public List<Task> findTodoTasks(String assignee) {
        return taskService.createTaskQuery()
                .taskAssignee(assignee)
                .active()
                .orderByTaskCreateTime()
                .desc()
                .list();
    }

    @Override
    public List<Task> findTodoTasks(String assignee, int firstResult, int maxResults) {
        return taskService.createTaskQuery()
                .taskAssignee(assignee)
                .active()
                .orderByTaskCreateTime()
                .desc()
                .listPage(firstResult, maxResults);
    }

    @Override
    public void completeTask(String taskId, Map<String, Object> variables, String userId) {
        if (userId != null) {
            identityService.setAuthenticatedUserId(userId);
        }
        try {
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
    public void completeTask(String taskId, Map<String, Object> variables) {
        completeTask(taskId, variables, null);
    }

    @Override
    public void approveTask(String taskId, boolean approved, String comment, Map<String, Object> variables, String userId) {
        variables = variables == null ? new HashMap<>() : new HashMap<>(variables);
        variables.put("approved", approved);
        variables.put("comment", comment);
        identityService.setAuthenticatedUserId(userId);
        try {
            if (comment != null && !comment.trim().isEmpty()) {
                Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
                if (task == null) {
                    throw new FlowableObjectNotFoundException("Task not found: " + taskId, Task.class);
                }
                taskService.addComment(taskId, task.getProcessInstanceId(), comment);
            }
            completeTask(taskId, variables, userId);
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }

    @Override
    public void rejectTask(String taskId, String comment, String userId) {
        approveTask(taskId, false, comment, null, userId);
    }

    @Override
    public ProcessInstance getProcessInstance(String processInstanceId) {
        ProcessInstance instance = runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
        if (instance == null) {
            throw new FlowableObjectNotFoundException("Process instance not found: " + processInstanceId, ProcessInstance.class);
        }
        return instance;
    }

    @Override
    public List<ProcessInstance> getProcessInstancesByBusinessKey(String businessKey) {
        return runtimeService.createProcessInstanceQuery()
                .processInstanceBusinessKey(businessKey)
                .list();
    }

    @Override
    public Map<String, Object> getProcessVariables(String processInstanceId) {
        return runtimeService.getVariables(processInstanceId);
    }

    @Override
    public void setProcessVariables(String processInstanceId, Map<String, Object> variables) {
        runtimeService.setVariables(processInstanceId, variables);
    }

    @Override
    public void terminateProcessInstance(String processInstanceId, String reason, String userId) {
        if (userId != null) {
            identityService.setAuthenticatedUserId(userId);
        }
        try {
            runtimeService.deleteProcessInstance(processInstanceId, reason);
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }

    @Override
    public void deleteProcessInstance(String processInstanceId, String deleteReason) {
        runtimeService.deleteProcessInstance(processInstanceId, deleteReason);
    }

    @Override
    public List<HistoricTaskInstance> getProcessHistory(String processInstanceId) {
        return historyService.createHistoricTaskInstanceQuery()
                .processInstanceId(processInstanceId)
                .orderByHistoricTaskInstanceStartTime()
                .asc()
                .list();
    }

    @Override
    public void delegateTask(String taskId, String userId, String delegateUserId) {
        if (delegateUserId != null) {
            identityService.setAuthenticatedUserId(delegateUserId);
        }
        try {
            taskService.delegateTask(taskId, userId);
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }

    @Override
    public void claimTask(String taskId, String userId) {
        taskService.claim(taskId, userId);
    }

    @Override
    public void assignTask(String taskId, String userId) {
        taskService.setAssignee(taskId, userId);
    }

    @Override
    public void suspendProcessDefinition(String processDefinitionId) {
        repositoryService.suspendProcessDefinitionById(processDefinitionId);
    }

    @Override
    public void activateProcessDefinition(String processDefinitionId) {
        repositoryService.activateProcessDefinitionById(processDefinitionId);
    }

    @Override
    public void suspendProcessInstance(String processInstanceId) {
        runtimeService.suspendProcessInstanceById(processInstanceId);
    }

    @Override
    public void activateProcessInstance(String processInstanceId) {
        runtimeService.activateProcessInstanceById(processInstanceId);
    }

    @Override
    public InputStream getProcessDefinitionResource(String processDefinitionId, String resourceName) {
        return repositoryService.getResourceAsStream(
                repositoryService.getProcessDefinition(processDefinitionId).getDeploymentId(),
                resourceName
        );
    }

    @Override
    public InputStream getProcessDiagram(String processInstanceId) {
        var instance = historyService.createHistoricProcessInstanceQuery().processInstanceId(processInstanceId).singleResult();
        if (instance == null) throw new FlowableObjectNotFoundException("Process instance not found: " + processInstanceId);
        var model = repositoryService.getBpmnModel(instance.getProcessDefinitionId());
        if (model.getLocationMap().isEmpty()) {
            throw new FlowableObjectNotFoundException("Process diagram not found: " + processInstanceId);
        }
        List<String> highlighted = instance.getEndTime() == null
                ? runtimeService.getActiveActivityIds(processInstanceId)
                : instance.getEndActivityId() == null ? List.of() : List.of(instance.getEndActivityId());
        var config = engine.getProcessEngineConfiguration();
        return config.getProcessDiagramGenerator().generateDiagram(model, "png", highlighted, List.of(),
                config.getActivityFontName(), config.getLabelFontName(), config.getAnnotationFontName(), null, 1.0, true);
    }

    @Override
    public List<ProcessInstance> searchProcessInstances(String processDefinitionKey, String businessKey, String startUserId, int firstResult, int maxResults) {
        return searchProcessInstances(processDefinitionKey, businessKey, startUserId, null, firstResult, maxResults);
    }

    @Override
    public List<ProcessInstance> searchProcessInstances(String processDefinitionKey, String businessKey, String startUserId,
                                                       String state, int firstResult, int maxResults) {
        var query = runtimeService.createProcessInstanceQuery();
        if (state != null && !state.isBlank()) {
            switch (state) {
                case "active", "running" -> query.active();
                case "suspended" -> query.suspended();
                default -> throw new IllegalArgumentException("Unsupported runtime process state: " + state);
            }
        }
        
        if (processDefinitionKey != null && !processDefinitionKey.trim().isEmpty()) {
            query.processDefinitionKey(processDefinitionKey);
        }
        
        if (businessKey != null && !businessKey.trim().isEmpty()) {
            query.processInstanceBusinessKey(businessKey);
        }
        
        if (startUserId != null && !startUserId.trim().isEmpty()) {
            query.startedBy(startUserId);
        }
        
        return query.orderByStartTime().desc().listPage(firstResult, maxResults);
    }

    @Override
    public List<ProcessDefinition> getProcessDefinitions(int firstResult, int maxResults) {
        return repositoryService.createProcessDefinitionQuery()
                .active()
                .orderByProcessDefinitionName()
                .asc()
                .listPage(firstResult, maxResults);
    }

    @Override
    public ProcessDefinition getLatestProcessDefinitionByKey(String processDefinitionKey) {
        return repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(processDefinitionKey)
                .latestVersion()
                .singleResult();
    }

    @Override
    public void deleteDeployment(String deploymentId, boolean cascade) {
        repositoryService.deleteDeployment(deploymentId, cascade);
    }

}
