package com.chennian.storytelling.workflow.service;

import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * 工作流任务服务接口
 *
 * @author chennian
 */
public interface WorkflowTaskService {

    /**
     * 获取任务列表
     *
     * @param assignee 任务处理人
     * @param processDefinitionKey 流程定义Key
     * @param businessKey 业务Key
     * @param taskName 任务名称
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @param firstResult 起始位置
     * @param maxResults 最大结果数
     * @return 任务列表
     */
    List<Task> getTaskList(String assignee, String processDefinitionKey, String businessKey, 
                          String taskName, Date startTime, Date endTime, 
                          int firstResult, int maxResults);

    /**
     * 获取任务列表（简化版）
     *
     * @param assignee 任务处理人
     * @param firstResult 起始位置
     * @param maxResults 最大结果数
     * @return 任务列表
     */
    List<Task> getTaskList(String assignee, int firstResult, int maxResults);

    List<Task> getTaskList(String assignee, String processDefinitionKey, String state, int firstResult, int maxResults);

    /**
     * 获取任务详情
     *
     * @param taskId 任务ID
     * @return 任务详情
     */
    Task getTaskDetail(String taskId);

    /**
     * 设置任务优先级
     *
     * @param taskId 任务ID
     * @param priority 优先级
     */
    void setTaskPriority(String taskId, int priority);

    /**
     * 认领任务
     *
     * @param taskId 任务ID
     * @param userId 用户ID
     */
    void claimTask(String taskId, String userId);

    /**
     * 完成任务
     *
     * @param taskId 任务ID
     * @param variables 任务变量
     * @param userId 用户ID
     */
    void completeTask(String taskId, Map<String, Object> variables, String userId);

    void completeTask(String taskId, Map<String, Object> variables, String userId, String comment);

    /**
     * 转办任务
     *
     * @param taskId 任务ID
     * @param targetUserId 目标用户ID
     * @param userId 当前用户ID
     */
    void transferTask(String taskId, String targetUserId, String userId);

    void transferTask(String taskId, String targetUserId, String userId, String reason);

    /**
     * 委派任务
     *
     * @param taskId 任务ID
     * @param targetUserId 目标用户ID
     * @param userId 当前用户ID
     */
    void delegateTask(String taskId, String targetUserId, String userId);

    void delegateTask(String taskId, String targetUserId, String userId, String reason);

    /**
     * 退回任务
     *
     * @param taskId 任务ID
     * @param targetActivityId 目标活动ID
     * @param reason 退回原因
     * @param userId 用户ID
     */
    void returnTask(String taskId, String targetActivityId, String reason, String userId);

    /**
     * 获取任务统计信息
     *
     * @param assignee 任务处理人
     * @return 统计信息
     */
    Map<String, Object> getTaskStatistics(String assignee);

    Map<String, Object> getTaskStatistics(String assignee, String processDefinitionKey);

    List<HistoricTaskInstance> getHistoryTasks(String assignee, String processInstanceId, int firstResult, int maxResults);

    /**
     * 获取历史任务列表
     *
     * @param assignee 任务处理人
     * @param processDefinitionKey 流程定义Key
     * @param businessKey 业务Key
     * @param taskName 任务名称
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @param firstResult 起始位置
     * @param maxResults 最大结果数
     * @return 历史任务列表
     */
    List<HistoricTaskInstance> getHistoricTaskList(String assignee, String processDefinitionKey, String businessKey,
                                                  String taskName, Date startTime, Date endTime,
                                                  int firstResult, int maxResults);

    /**
     * 获取任务变量
     *
     * @param taskId 任务ID
     * @return 任务变量
     */
    Map<String, Object> getTaskVariables(String taskId);

    /**
     * 设置任务变量
     *
     * @param taskId 任务ID
     * @param variables 任务变量
     */
    void setTaskVariables(String taskId, Map<String, Object> variables);

    /**
     * 添加任务评论
     *
     * @param taskId 任务ID
     * @param processInstanceId 流程实例ID
     * @param message 评论内容
     * @param userId 用户ID
     */
    void addTaskComment(String taskId, String processInstanceId, String message, String userId);

    /**
     * 获取任务评论
     *
     * @param taskId 任务ID
     * @return 评论列表
     */
    List<Map<String, Object>> getTaskComments(String taskId);

    /**
     * 设置任务到期时间
     *
     * @param taskId 任务ID
     * @param dueDate 到期时间
     */
    void setTaskDueDate(String taskId, Date dueDate);

    /**
     * 获取候选任务列表
     *
     * @param candidateUser 候选用户
     * @param candidateGroups 候选组列表
     * @param firstResult 起始位置
     * @param maxResults 最大结果数
     * @return 候选任务列表
     */
    List<Task> getCandidateTaskList(String candidateUser, List<String> candidateGroups, int firstResult, int maxResults);

    /**
     * 批量完成任务
     *
     * @param taskIds 任务ID列表
     * @param variables 任务变量
     * @param userId 用户ID
     */
    void batchCompleteTask(List<String> taskIds, Map<String, Object> variables, String userId);

    void batchCompleteTask(List<String> taskIds, Map<String, Object> variables, String userId, String comment);

    /**
     * 获取任务表单数据
     *
     * @param taskId 任务ID
     * @return 表单数据
     */
    Map<String, Object> getTaskFormData(String taskId);

    /**
     * 提交任务表单
     *
     * @param taskId 任务ID
     * @param formData 表单数据
     * @param userId 用户ID
     */
    void submitTaskForm(String taskId, Map<String, Object> formData, String userId);

    /**
     * 获取任务审批历史
     *
     * @param processInstanceId 流程实例ID
     * @return 审批历史列表
     */
    List<Map<String, Object>> getTaskApprovalHistory(String processInstanceId);

    /**
     * 设置任务提醒
     *
     * @param taskId 任务ID
     * @param reminderTime 提醒时间
     * @param reminderMessage 提醒消息
     */
    void setTaskReminder(String taskId, Date reminderTime, String reminderMessage);

    /**
     * 取消任务提醒
     *
     * @param taskId 任务ID
     */
    void cancelTaskReminder(String taskId);

}
