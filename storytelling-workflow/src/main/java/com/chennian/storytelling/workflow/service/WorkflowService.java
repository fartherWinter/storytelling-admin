package com.chennian.storytelling.workflow.service;

import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

/**
 * 工作流服务接口
 *
 * @author chennian
 */
public interface WorkflowService {

    /**
     * 部署流程定义
     *
     * @param name 部署名称
     * @param file 流程定义文件
     * @return 部署对象
     */
    Deployment deployProcess(String name, MultipartFile file);

    /**
     * 部署流程定义
     *
     * @param name 部署名称
     * @param resourceName 资源名称
     * @param inputStream 输入流
     * @return 部署对象
     */
    Deployment deployProcess(String name, String resourceName, InputStream inputStream);

    Deployment deployProcess(String name, String resourceName, InputStream inputStream, String category, String tenantId);

    /**
     * 启动流程实例
     *
     * @param processDefinitionKey 流程定义Key
     * @param businessKey 业务Key
     * @param variables 流程变量
     * @param startUserId 启动用户ID
     * @return 流程实例
     */
    ProcessInstance startProcess(String processDefinitionKey, String businessKey, Map<String, Object> variables, String startUserId);

    /**
     * 启动流程实例
     *
     * @param processDefinitionKey 流程定义Key
     * @param businessKey 业务Key
     * @param variables 流程变量
     * @return 流程实例
     */
    ProcessInstance startProcess(String processDefinitionKey, String businessKey, Map<String, Object> variables);

    /**
     * 查询待办任务
     *
     * @param assignee 任务处理人
     * @return 待办任务列表
     */
    List<Task> findTodoTasks(String assignee);

    /**
     * 查询待办任务（分页）
     *
     * @param assignee 任务处理人
     * @param firstResult 起始位置
     * @param maxResults 最大结果数
     * @return 待办任务列表
     */
    List<Task> findTodoTasks(String assignee, int firstResult, int maxResults);

    /**
     * 完成任务
     *
     * @param taskId 任务ID
     * @param variables 任务变量
     * @param userId 用户ID
     */
    void completeTask(String taskId, Map<String, Object> variables, String userId);

    /**
     * 完成任务
     *
     * @param taskId 任务ID
     * @param variables 任务变量
     */
    void completeTask(String taskId, Map<String, Object> variables);

    /**
     * 审批任务
     *
     * @param taskId 任务ID
     * @param approved 是否通过
     * @param comment 审批意见
     * @param variables 任务变量
     * @param userId 用户ID
     */
    void approveTask(String taskId, boolean approved, String comment, Map<String, Object> variables, String userId);

    /**
     * 拒绝任务
     *
     * @param taskId 任务ID
     * @param comment 拒绝原因
     * @param userId 用户ID
     */
    void rejectTask(String taskId, String comment, String userId);

    /**
     * 获取流程实例
     *
     * @param processInstanceId 流程实例ID
     * @return 流程实例
     */
    ProcessInstance getProcessInstance(String processInstanceId);

    /**
     * 根据业务Key获取流程实例
     *
     * @param businessKey 业务Key
     * @return 流程实例列表
     */
    List<ProcessInstance> getProcessInstancesByBusinessKey(String businessKey);

    /**
     * 获取流程变量
     *
     * @param processInstanceId 流程实例ID
     * @return 流程变量
     */
    Map<String, Object> getProcessVariables(String processInstanceId);

    /**
     * 设置流程变量
     *
     * @param processInstanceId 流程实例ID
     * @param variables 流程变量
     */
    void setProcessVariables(String processInstanceId, Map<String, Object> variables);

    /**
     * 终止流程实例
     *
     * @param processInstanceId 流程实例ID
     * @param reason 终止原因
     * @param userId 用户ID
     */
    void terminateProcessInstance(String processInstanceId, String reason, String userId);

    /**
     * 删除流程实例
     *
     * @param processInstanceId 流程实例ID
     * @param deleteReason 删除原因
     */
    void deleteProcessInstance(String processInstanceId, String deleteReason);

    /**
     * 获取流程历史
     *
     * @param processInstanceId 流程实例ID
     * @return 历史任务列表
     */
    List<HistoricTaskInstance> getProcessHistory(String processInstanceId);

    /**
     * 委派任务
     *
     * @param taskId 任务ID
     * @param userId 委派给的用户ID
     * @param delegateUserId 委派人用户ID
     */
    void delegateTask(String taskId, String userId, String delegateUserId);

    /**
     * 认领任务
     *
     * @param taskId 任务ID
     * @param userId 用户ID
     */
    void claimTask(String taskId, String userId);

    /**
     * 转办任务
     *
     * @param taskId 任务ID
     * @param userId 转办给的用户ID
     */
    void assignTask(String taskId, String userId);

    /**
     * 挂起流程定义
     *
     * @param processDefinitionId 流程定义ID
     */
    void suspendProcessDefinition(String processDefinitionId);

    /**
     * 激活流程定义
     *
     * @param processDefinitionId 流程定义ID
     */
    void activateProcessDefinition(String processDefinitionId);

    /**
     * 挂起流程实例
     *
     * @param processInstanceId 流程实例ID
     */
    void suspendProcessInstance(String processInstanceId);

    /**
     * 激活流程实例
     *
     * @param processInstanceId 流程实例ID
     */
    void activateProcessInstance(String processInstanceId);

    /**
     * 获取流程定义资源
     *
     * @param processDefinitionId 流程定义ID
     * @param resourceName 资源名称
     * @return 资源输入流
     */
    InputStream getProcessDefinitionResource(String processDefinitionId, String resourceName);

    /**
     * 获取流程图
     *
     * @param processInstanceId 流程实例ID
     * @return 流程图输入流
     */
    InputStream getProcessDiagram(String processInstanceId);

    /**
     * 搜索流程实例
     *
     * @param processDefinitionKey 流程定义Key
     * @param businessKey 业务Key
     * @param startUserId 启动用户ID
     * @param firstResult 起始位置
     * @param maxResults 最大结果数
     * @return 流程实例列表
     */
    List<ProcessInstance> searchProcessInstances(String processDefinitionKey, String businessKey, String startUserId, int firstResult, int maxResults);

    List<ProcessInstance> searchProcessInstances(String processDefinitionKey, String businessKey, String startUserId,
                                                String state, int firstResult, int maxResults);

    /**
     * 获取流程定义列表
     *
     * @param firstResult 起始位置
     * @param maxResults 最大结果数
     * @return 流程定义列表
     */
    List<ProcessDefinition> getProcessDefinitions(int firstResult, int maxResults);

    /**
     * 根据Key获取最新的流程定义
     *
     * @param processDefinitionKey 流程定义Key
     * @return 流程定义
     */
    ProcessDefinition getLatestProcessDefinitionByKey(String processDefinitionKey);

    /**
     * 删除流程部署
     *
     * @param deploymentId 部署ID
     * @param cascade 是否级联删除
     */
    void deleteDeployment(String deploymentId, boolean cascade);

}
