package com.chennian.storytelling.workflow.util;

import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.UserTask;
import org.flowable.engine.HistoryService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.history.HistoricActivityInstance;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.Execution;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;
import org.springframework.util.StringUtils;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 工作流工具类
 *
 * @author chennian
 */
public class WorkflowUtils {

    private static final ThreadLocal<SimpleDateFormat> DATE_FORMAT =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("yyyy-MM-dd HH:mm:ss"));

    public static String getActivityName(DelegateExecution execution) {
        FlowElement element = execution.getCurrentFlowElement();
        return element == null ? null : element.getName();
    }

    public static int pageOffset(int pageNum, int pageSize) {
        if (pageNum < 1 || pageSize < 1 || pageSize > 1000) {
            throw new IllegalArgumentException("pageNum must be positive and pageSize must be between 1 and 1000");
        }
        long offset = (long) (pageNum - 1) * pageSize;
        if (offset > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Page offset exceeds the supported range");
        }
        return (int) offset;
    }

    /**
     * 将Task转换为Map
     */
    public static Map<String, Object> taskToMap(Task task) {
        if (task == null) {
            return null;
        }
        
        Map<String, Object> map = new HashMap<>();
        map.put("id", task.getId());
        map.put("name", task.getName());
        map.put("description", task.getDescription());
        map.put("assignee", task.getAssignee());
        map.put("owner", task.getOwner());
        map.put("delegationState", task.getDelegationState() != null ? task.getDelegationState().toString() : null);
        map.put("processInstanceId", task.getProcessInstanceId());
        map.put("executionId", task.getExecutionId());
        map.put("processDefinitionId", task.getProcessDefinitionId());
        map.put("taskDefinitionKey", task.getTaskDefinitionKey());
        map.put("priority", task.getPriority());
        map.put("createTime", task.getCreateTime() != null ? DATE_FORMAT.get().format(task.getCreateTime()) : null);
        map.put("dueDate", task.getDueDate() != null ? DATE_FORMAT.get().format(task.getDueDate()) : null);
        map.put("category", task.getCategory());
        map.put("parentTaskId", task.getParentTaskId());
        map.put("tenantId", task.getTenantId());
        map.put("formKey", task.getFormKey());
        map.put("taskDefinitionId", task.getTaskDefinitionId());
        map.put("suspended", task.isSuspended());
        
        return map;
    }

    /**
     * 将HistoricTaskInstance转换为Map
     */
    public static Map<String, Object> historicTaskToMap(HistoricTaskInstance historicTask) {
        if (historicTask == null) {
            return null;
        }
        
        Map<String, Object> map = new HashMap<>();
        map.put("id", historicTask.getId());
        map.put("name", historicTask.getName());
        map.put("description", historicTask.getDescription());
        map.put("assignee", historicTask.getAssignee());
        map.put("owner", historicTask.getOwner());
        map.put("processInstanceId", historicTask.getProcessInstanceId());
        map.put("executionId", historicTask.getExecutionId());
        map.put("processDefinitionId", historicTask.getProcessDefinitionId());
        map.put("taskDefinitionKey", historicTask.getTaskDefinitionKey());
        map.put("priority", historicTask.getPriority());
        map.put("createTime", historicTask.getCreateTime() != null ? DATE_FORMAT.get().format(historicTask.getCreateTime()) : null);
        map.put("startTime", historicTask.getStartTime() != null ? DATE_FORMAT.get().format(historicTask.getStartTime()) : null);
        map.put("endTime", historicTask.getEndTime() != null ? DATE_FORMAT.get().format(historicTask.getEndTime()) : null);
        map.put("dueDate", historicTask.getDueDate() != null ? DATE_FORMAT.get().format(historicTask.getDueDate()) : null);
        map.put("category", historicTask.getCategory());
        map.put("parentTaskId", historicTask.getParentTaskId());
        map.put("tenantId", historicTask.getTenantId());
        map.put("formKey", historicTask.getFormKey());
        map.put("taskDefinitionId", historicTask.getTaskDefinitionId());
        map.put("deleteReason", historicTask.getDeleteReason());
        
        // 计算任务持续时间
        if (historicTask.getStartTime() != null && historicTask.getEndTime() != null) {
            long duration = historicTask.getEndTime().getTime() - historicTask.getStartTime().getTime();
            map.put("durationInMillis", duration);
            map.put("durationInMinutes", duration / (1000 * 60));
        }
        
        return map;
    }

    /**
     * 将ProcessInstance转换为Map
     */
    public static Map<String, Object> processInstanceToMap(ProcessInstance processInstance) {
        if (processInstance == null) {
            return null;
        }
        
        Map<String, Object> map = new HashMap<>();
        map.put("id", processInstance.getId());
        map.put("name", processInstance.getName());
        map.put("description", processInstance.getDescription());
        map.put("processDefinitionId", processInstance.getProcessDefinitionId());
        map.put("processDefinitionKey", processInstance.getProcessDefinitionKey());
        map.put("processDefinitionName", processInstance.getProcessDefinitionName());
        map.put("processDefinitionVersion", processInstance.getProcessDefinitionVersion());
        map.put("businessKey", processInstance.getBusinessKey());
        map.put("startUserId", processInstance.getStartUserId());
        map.put("startTime", processInstance.getStartTime() != null ? DATE_FORMAT.get().format(processInstance.getStartTime()) : null);
        map.put("tenantId", processInstance.getTenantId());
        map.put("suspended", processInstance.isSuspended());
        map.put("ended", processInstance.isEnded());
        map.put("activityId", processInstance.getActivityId());
        
        return map;
    }

    /**
     * 将HistoricProcessInstance转换为Map
     */
    public static Map<String, Object> historicProcessInstanceToMap(HistoricProcessInstance historicProcessInstance) {
        if (historicProcessInstance == null) {
            return null;
        }
        
        Map<String, Object> map = new HashMap<>();
        map.put("id", historicProcessInstance.getId());
        map.put("name", historicProcessInstance.getName());
        map.put("description", historicProcessInstance.getDescription());
        map.put("processDefinitionId", historicProcessInstance.getProcessDefinitionId());
        map.put("processDefinitionKey", historicProcessInstance.getProcessDefinitionKey());
        map.put("processDefinitionName", historicProcessInstance.getProcessDefinitionName());
        map.put("processDefinitionVersion", historicProcessInstance.getProcessDefinitionVersion());
        map.put("businessKey", historicProcessInstance.getBusinessKey());
        map.put("startUserId", historicProcessInstance.getStartUserId());
        map.put("startTime", historicProcessInstance.getStartTime() != null ? DATE_FORMAT.get().format(historicProcessInstance.getStartTime()) : null);
        map.put("endTime", historicProcessInstance.getEndTime() != null ? DATE_FORMAT.get().format(historicProcessInstance.getEndTime()) : null);
        map.put("tenantId", historicProcessInstance.getTenantId());
        map.put("deleteReason", historicProcessInstance.getDeleteReason());
        
        // 计算流程持续时间
        if (historicProcessInstance.getStartTime() != null && historicProcessInstance.getEndTime() != null) {
            long duration = historicProcessInstance.getEndTime().getTime() - historicProcessInstance.getStartTime().getTime();
            map.put("durationInMillis", duration);
            map.put("durationInMinutes", duration / (1000 * 60));
        }
        
        return map;
    }

    /**
     * 将HistoricActivityInstance转换为Map
     */
    public static Map<String, Object> historicActivityToMap(HistoricActivityInstance historicActivity) {
        if (historicActivity == null) {
            return null;
        }
        
        Map<String, Object> map = new HashMap<>();
        map.put("id", historicActivity.getId());
        map.put("activityId", historicActivity.getActivityId());
        map.put("activityName", historicActivity.getActivityName());
        map.put("activityType", historicActivity.getActivityType());
        map.put("processDefinitionId", historicActivity.getProcessDefinitionId());
        map.put("processInstanceId", historicActivity.getProcessInstanceId());
        map.put("executionId", historicActivity.getExecutionId());
        map.put("taskId", historicActivity.getTaskId());
        map.put("assignee", historicActivity.getAssignee());
        map.put("startTime", historicActivity.getStartTime() != null ? DATE_FORMAT.get().format(historicActivity.getStartTime()) : null);
        map.put("endTime", historicActivity.getEndTime() != null ? DATE_FORMAT.get().format(historicActivity.getEndTime()) : null);
        map.put("tenantId", historicActivity.getTenantId());
        map.put("deleteReason", historicActivity.getDeleteReason());
        
        // 计算活动持续时间
        if (historicActivity.getStartTime() != null && historicActivity.getEndTime() != null) {
            long duration = historicActivity.getEndTime().getTime() - historicActivity.getStartTime().getTime();
            map.put("durationInMillis", duration);
            map.put("durationInMinutes", duration / (1000 * 60));
        }
        
        return map;
    }

    /**
     * 将ProcessDefinition转换为Map
     */
    public static Map<String, Object> processDefinitionToMap(ProcessDefinition processDefinition) {
        if (processDefinition == null) {
            return null;
        }
        
        Map<String, Object> map = new HashMap<>();
        map.put("id", processDefinition.getId());
        map.put("key", processDefinition.getKey());
        map.put("name", processDefinition.getName());
        map.put("description", processDefinition.getDescription());
        map.put("version", processDefinition.getVersion());
        map.put("category", processDefinition.getCategory());
        map.put("deploymentId", processDefinition.getDeploymentId());
        map.put("resourceName", processDefinition.getResourceName());
        map.put("diagramResourceName", processDefinition.getDiagramResourceName());
        map.put("tenantId", processDefinition.getTenantId());
        map.put("suspended", processDefinition.isSuspended());
        map.put("hasStartFormKey", processDefinition.hasStartFormKey());
        map.put("hasGraphicalNotation", processDefinition.hasGraphicalNotation());
        
        return map;
    }

    /**
     * 获取流程定义中的所有用户任务
     */
    public static List<Map<String, Object>> getUserTasks(RepositoryService repositoryService, String processDefinitionId) {
        List<Map<String, Object>> userTasks = new ArrayList<>();
        
        BpmnModel bpmnModel = repositoryService.getBpmnModel(processDefinitionId);
        if (bpmnModel != null) {
            Collection<Process> processes = bpmnModel.getProcesses();
            for (Process process : processes) {
                Collection<FlowElement> flowElements = process.getFlowElements();
                for (FlowElement flowElement : flowElements) {
                    if (flowElement instanceof UserTask) {
                        UserTask userTask = (UserTask) flowElement;
                        Map<String, Object> taskMap = new HashMap<>();
                        taskMap.put("id", userTask.getId());
                        taskMap.put("name", userTask.getName());
                        taskMap.put("assignee", userTask.getAssignee());
                        taskMap.put("candidateUsers", userTask.getCandidateUsers());
                        taskMap.put("candidateGroups", userTask.getCandidateGroups());
                        taskMap.put("formKey", userTask.getFormKey());
                        taskMap.put("priority", userTask.getPriority());
                        taskMap.put("dueDate", userTask.getDueDate());
                        taskMap.put("category", userTask.getCategory());
                        userTasks.add(taskMap);
                    }
                }
            }
        }
        
        return userTasks;
    }

    /**
     * 获取当前活动的节点
     */
    public static List<String> getCurrentActivityIds(RuntimeService runtimeService, String processInstanceId) {
        List<Execution> executions = runtimeService.createExecutionQuery()
                .processInstanceId(processInstanceId)
                .list();
        
        return executions.stream()
                .map(Execution::getActivityId)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    /**
     * 检查用户是否有任务权限
     */
    public static boolean hasTaskPermission(TaskService taskService, String taskId, String userId) {
        if (!StringUtils.hasText(taskId) || !StringUtils.hasText(userId)) {
            return false;
        }
        
        Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            return false;
        }
        
        // 检查是否是任务的执行人
        if (userId.equals(task.getAssignee())) {
            return true;
        }
        
        // 检查是否是任务的所有者
        if (userId.equals(task.getOwner())) {
            return true;
        }
        
        // 检查是否是候选用户
        long candidateCount = taskService.createTaskQuery()
                .taskId(taskId)
                .taskCandidateUser(userId)
                .count();
        
        return candidateCount > 0;
    }

    /**
     * 格式化变量值
     */
    public static Object formatVariableValue(Object value) {
        if (value == null) {
            return null;
        }
        
        if (value instanceof Date) {
            return DATE_FORMAT.get().format((Date) value);
        }
        
        return value;
    }

    /**
     * 构建流程历史轨迹
     */
    public static List<Map<String, Object>> buildProcessTrace(HistoryService historyService, String processInstanceId) {
        List<HistoricActivityInstance> historicActivities = historyService.createHistoricActivityInstanceQuery()
                .processInstanceId(processInstanceId)
                .orderByHistoricActivityInstanceStartTime()
                .asc()
                .list();
        
        return historicActivities.stream()
                .map(WorkflowUtils::historicActivityToMap)
                .collect(Collectors.toList());
    }

    /**
     * 生成唯一的业务Key
     */
    public static String generateBusinessKey(String prefix) {
        return prefix + "_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8);
    }

    /**
     * 验证流程定义Key格式
     */
    public static boolean isValidProcessDefinitionKey(String key) {
        if (!StringUtils.hasText(key)) {
            return false;
        }
        
        // 流程定义Key只能包含字母、数字、下划线和连字符
        return key.matches("^[a-zA-Z0-9_-]+$");
    }

    /**
     * 获取任务状态描述
     */
    public static String getTaskStateDescription(Task task) {
        if (task == null) {
            return "未知";
        }
        
        if (task.isSuspended()) {
            return "已挂起";
        }
        
        if (task.getAssignee() != null) {
            return "已分配";
        }
        
        return "待认领";
    }

    /**
     * 获取流程实例状态描述
     */
    public static String getProcessInstanceStateDescription(ProcessInstance processInstance) {
        if (processInstance == null) {
            return "未知";
        }
        
        if (processInstance.isSuspended()) {
            return "已挂起";
        }
        
        if (processInstance.isEnded()) {
            return "已结束";
        }
        
        return "运行中";
    }

}
