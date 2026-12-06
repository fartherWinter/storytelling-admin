package com.chennian.storytelling.workflow.listener;

import lombok.extern.slf4j.Slf4j;
import com.chennian.storytelling.workflow.util.WorkflowUtils;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.ExecutionListener;
import org.springframework.stereotype.Component;

/**
 * 活动结束监听器
 *
 * @author chennian
 */
@Slf4j
@Component
public class ActivityEndListener implements ExecutionListener {

    @Override
    public void notify(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String activityName = WorkflowUtils.getActivityName(execution);
        String processInstanceId = execution.getProcessInstanceId();
        String processDefinitionKey = execution.getProcessDefinitionId();
        
        log.info("活动结束 - 活动ID: {}, 活动名称: {}, 流程实例ID: {}, 流程定义Key: {}", 
                activityId, activityName, processInstanceId, processDefinitionKey);
        
        try {
            // 设置活动结束时间
            execution.setVariable("activity_" + activityId + "_endTime", System.currentTimeMillis());
            
            // 计算活动耗时
            calculateActivityDuration(execution, activityId);
            
            // 记录活动结束日志
            recordActivityEndLog(execution);
            
            // 处理活动结果
            processActivityResult(execution);
            
            // 更新流程进度
            updateProcessProgress(execution);
            
            // 发送活动结束通知
            sendActivityEndNotification(execution);
            
            // 清理活动临时数据
            cleanupActivityTemporaryData(execution, activityId);
            
            // 执行活动后置处理
            performPostActivityProcessing(execution);
            
        } catch (Exception e) {
            log.error("活动结束监听器执行异常 - 活动ID: {}, 流程实例ID: {}", activityId, processInstanceId, e);
            // 不抛出异常，避免影响流程正常执行
        }
    }
    
    /**
     * 计算活动耗时
     */
    private void calculateActivityDuration(DelegateExecution execution, String activityId) {
        Object startTimeObj = execution.getVariable("activity_" + activityId + "_startTime");
        if (startTimeObj != null) {
            long startTime = (Long) startTimeObj;
            long endTime = System.currentTimeMillis();
            long duration = endTime - startTime;
            
            execution.setVariable("activity_" + activityId + "_duration", duration);
            
            log.info("活动耗时计算完成 - 活动ID: {}, 流程实例ID: {}, 耗时: {}ms", 
                    activityId, execution.getProcessInstanceId(), duration);
        }
    }
    
    /**
     * 记录活动结束日志
     */
    private void recordActivityEndLog(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String activityName = WorkflowUtils.getActivityName(execution);
        
        // TODO: 实现活动结束日志记录逻辑
        log.info("记录活动结束日志 - 活动ID: {}, 活动名称: {}, 流程实例ID: {}", 
                activityId, activityName, execution.getProcessInstanceId());
    }
    
    /**
     * 处理活动结果
     */
    private void processActivityResult(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        
        // 根据活动类型处理不同的结果
        switch (activityId) {
            case "userTask":
                processUserTaskResult(execution);
                break;
            case "serviceTask":
                processServiceTaskResult(execution);
                break;
            case "exclusiveGateway":
                processGatewayResult(execution);
                break;
            case "parallelGateway":
                processParallelGatewayResult(execution);
                break;
            default:
                processDefaultActivityResult(execution);
                break;
        }
    }
    
    /**
     * 处理用户任务结果
     */
    private void processUserTaskResult(DelegateExecution execution) {
        String approvalResult = (String) execution.getVariable("approvalResult");
        log.info("处理用户任务结果 - 活动ID: {}, 流程实例ID: {}, 审批结果: {}", 
                execution.getCurrentActivityId(), execution.getProcessInstanceId(), approvalResult);
        
        // TODO: 实现用户任务结果处理逻辑
    }
    
    /**
     * 处理服务任务结果
     */
    private void processServiceTaskResult(DelegateExecution execution) {
        String taskResult = (String) execution.getVariable("serviceTaskResult");
        log.info("处理服务任务结果 - 活动ID: {}, 流程实例ID: {}, 任务结果: {}", 
                execution.getCurrentActivityId(), execution.getProcessInstanceId(), taskResult);
        
        // TODO: 实现服务任务结果处理逻辑
    }
    
    /**
     * 处理网关结果
     */
    private void processGatewayResult(DelegateExecution execution) {
        String gatewayCondition = (String) execution.getVariable("gatewayCondition");
        log.info("处理网关结果 - 活动ID: {}, 流程实例ID: {}, 网关条件: {}", 
                execution.getCurrentActivityId(), execution.getProcessInstanceId(), gatewayCondition);
        
        // TODO: 实现网关结果处理逻辑
    }
    
    /**
     * 处理并行网关结果
     */
    private void processParallelGatewayResult(DelegateExecution execution) {
        log.info("处理并行网关结果 - 活动ID: {}, 流程实例ID: {}", 
                execution.getCurrentActivityId(), execution.getProcessInstanceId());
        
        // TODO: 实现并行网关结果处理逻辑
    }
    
    /**
     * 处理默认活动结果
     */
    private void processDefaultActivityResult(DelegateExecution execution) {
        log.info("处理默认活动结果 - 活动ID: {}, 流程实例ID: {}", 
                execution.getCurrentActivityId(), execution.getProcessInstanceId());
        
        // TODO: 实现默认活动结果处理逻辑
    }
    
    /**
     * 更新流程进度
     */
    private void updateProcessProgress(DelegateExecution execution) {
        // TODO: 实现流程进度更新逻辑
        String activityId = execution.getCurrentActivityId();
        Integer currentProgress = calculateProgress(execution, activityId);
        
        if (currentProgress != null) {
            execution.setVariable("processProgress", currentProgress);
            log.info("更新流程进度 - 流程实例ID: {}, 进度: {}%", 
                    execution.getProcessInstanceId(), currentProgress);
        }
    }
    
    /**
     * 计算流程进度
     */
    private Integer calculateProgress(DelegateExecution execution, String activityId) {
        // TODO: 实现进度计算逻辑
        // 这里可以根据流程定义和当前活动位置计算进度
        return null;
    }
    
    /**
     * 发送活动结束通知
     */
    private void sendActivityEndNotification(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String activityName = WorkflowUtils.getActivityName(execution);
        
        // TODO: 实现活动结束通知逻辑
        log.info("发送活动结束通知 - 活动ID: {}, 活动名称: {}, 流程实例ID: {}", 
                activityId, activityName, execution.getProcessInstanceId());
    }
    
    /**
     * 清理活动临时数据
     */
    private void cleanupActivityTemporaryData(DelegateExecution execution, String activityId) {
        // 清理活动相关的临时变量
        execution.removeVariable("activity_" + activityId + "_tempData");
        execution.removeVariable("activity_" + activityId + "_tempFiles");
        
        log.info("清理活动临时数据完成 - 活动ID: {}, 流程实例ID: {}", 
                activityId, execution.getProcessInstanceId());
    }
    
    /**
     * 执行活动后置处理
     */
    private void performPostActivityProcessing(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        
        // 根据活动类型执行不同的后置处理
        if (activityId.contains("approval")) {
            handleApprovalPostProcessing(execution);
        } else if (activityId.contains("review")) {
            handleReviewPostProcessing(execution);
        } else if (activityId.contains("notification")) {
            handleNotificationPostProcessing(execution);
        }
        
        log.info("执行活动后置处理完成 - 活动ID: {}, 流程实例ID: {}", 
                activityId, execution.getProcessInstanceId());
    }
    
    /**
     * 处理审批后置逻辑
     */
    private void handleApprovalPostProcessing(DelegateExecution execution) {
        // TODO: 实现审批后置处理逻辑
        log.info("处理审批后置逻辑 - 活动ID: {}, 流程实例ID: {}", 
                execution.getCurrentActivityId(), execution.getProcessInstanceId());
    }
    
    /**
     * 处理审核后置逻辑
     */
    private void handleReviewPostProcessing(DelegateExecution execution) {
        // TODO: 实现审核后置处理逻辑
        log.info("处理审核后置逻辑 - 活动ID: {}, 流程实例ID: {}", 
                execution.getCurrentActivityId(), execution.getProcessInstanceId());
    }
    
    /**
     * 处理通知后置逻辑
     */
    private void handleNotificationPostProcessing(DelegateExecution execution) {
        // TODO: 实现通知后置处理逻辑
        log.info("处理通知后置逻辑 - 活动ID: {}, 流程实例ID: {}", 
                execution.getCurrentActivityId(), execution.getProcessInstanceId());
    }
    
}