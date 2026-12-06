package com.chennian.storytelling.workflow.listener;

import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.TaskListener;
import org.flowable.task.service.delegate.DelegateTask;
import org.springframework.stereotype.Component;

/**
 * 任务完成监听器
 *
 * @author chennian
 */
@Slf4j
@Component
public class TaskCompleteListener implements TaskListener {

    @Override
    public void notify(DelegateTask delegateTask) {
        String taskId = delegateTask.getId();
        String taskName = delegateTask.getName();
        String processInstanceId = delegateTask.getProcessInstanceId();
        String assignee = delegateTask.getAssignee();
        
        log.info("任务完成 - 任务ID: {}, 任务名称: {}, 流程实例ID: {}, 处理人: {}", 
                taskId, taskName, processInstanceId, assignee);
        
        try {
            // 设置任务完成时间
            delegateTask.setVariable("taskCompleteTime", System.currentTimeMillis());
            
            // 计算任务耗时
            calculateTaskDuration(delegateTask);
            
            // 设置任务状态
            delegateTask.setVariable("taskStatus", "COMPLETED");
            
            // 记录任务完成日志
            recordTaskCompleteLog(delegateTask);
            
            // 发送任务完成通知
            sendTaskCompleteNotification(delegateTask);
            
            // 更新任务统计信息
            updateTaskStatistics(delegateTask);
            
            // 处理任务结果
            processTaskResult(delegateTask);
            
            // 清理任务临时数据
            cleanupTaskTemporaryData(delegateTask);
            
        } catch (Exception e) {
            log.error("任务完成监听器执行异常 - 任务ID: {}", taskId, e);
            // 不抛出异常，避免影响任务正常完成
        }
    }
    
    /**
     * 计算任务耗时
     */
    private void calculateTaskDuration(DelegateTask delegateTask) {
        Object createTimeObj = delegateTask.getVariable("taskCreateTime");
        if (createTimeObj != null) {
            long createTime = (Long) createTimeObj;
            long completeTime = System.currentTimeMillis();
            long duration = completeTime - createTime;
            
            delegateTask.setVariable("taskDuration", duration);
            
            log.info("任务耗时计算完成 - 任务ID: {}, 耗时: {}ms", 
                    delegateTask.getId(), duration);
        }
    }
    
    /**
     * 记录任务完成日志
     */
    private void recordTaskCompleteLog(DelegateTask delegateTask) {
        // TODO: 实现任务完成日志记录逻辑
        String approvalResult = (String) delegateTask.getVariable("approvalResult");
        String comment = (String) delegateTask.getVariable("comment");
        
        log.info("记录任务完成日志 - 任务ID: {}, 审批结果: {}, 意见: {}", 
                delegateTask.getId(), approvalResult, comment);
    }
    
    /**
     * 发送任务完成通知
     */
    private void sendTaskCompleteNotification(DelegateTask delegateTask) {
        // TODO: 实现任务完成通知逻辑
        String assignee = delegateTask.getAssignee();
        String approvalResult = (String) delegateTask.getVariable("approvalResult");
        
        // 通知任务发起人
        String processStartUser = (String) delegateTask.getVariable("startUserId");
        if (processStartUser != null) {
            log.info("发送任务完成通知给发起人 - 任务ID: {}, 发起人: {}, 结果: {}", 
                    delegateTask.getId(), processStartUser, approvalResult);
        }
        
        // 通知下一个处理人
        String nextAssignee = (String) delegateTask.getVariable("nextAssignee");
        if (nextAssignee != null) {
            log.info("发送任务分配通知给下一个处理人 - 任务ID: {}, 下一个处理人: {}", 
                    delegateTask.getId(), nextAssignee);
        }
    }
    
    /**
     * 更新任务统计信息
     */
    private void updateTaskStatistics(DelegateTask delegateTask) {
        // TODO: 实现任务统计信息更新逻辑
        String assignee = delegateTask.getAssignee();
        if (assignee != null) {
            log.info("更新用户任务统计信息 - 用户: {}, 任务ID: {}", assignee, delegateTask.getId());
        }
    }
    
    /**
     * 处理任务结果
     */
    private void processTaskResult(DelegateTask delegateTask) {
        String approvalResult = (String) delegateTask.getVariable("approvalResult");
        
        if ("APPROVED".equals(approvalResult)) {
            // 处理审批通过的逻辑
            handleApprovalPassed(delegateTask);
        } else if ("REJECTED".equals(approvalResult)) {
            // 处理审批拒绝的逻辑
            handleApprovalRejected(delegateTask);
        } else if ("RETURNED".equals(approvalResult)) {
            // 处理退回的逻辑
            handleApprovalReturned(delegateTask);
        }
    }
    
    /**
     * 处理审批通过
     */
    private void handleApprovalPassed(DelegateTask delegateTask) {
        log.info("处理审批通过 - 任务ID: {}", delegateTask.getId());
        // TODO: 实现审批通过的业务逻辑
    }
    
    /**
     * 处理审批拒绝
     */
    private void handleApprovalRejected(DelegateTask delegateTask) {
        log.info("处理审批拒绝 - 任务ID: {}", delegateTask.getId());
        // TODO: 实现审批拒绝的业务逻辑
    }
    
    /**
     * 处理审批退回
     */
    private void handleApprovalReturned(DelegateTask delegateTask) {
        log.info("处理审批退回 - 任务ID: {}", delegateTask.getId());
        // TODO: 实现审批退回的业务逻辑
    }
    
    /**
     * 清理任务临时数据
     */
    private void cleanupTaskTemporaryData(DelegateTask delegateTask) {
        // 清理临时变量
        delegateTask.removeVariableLocal("tempTaskData");
        delegateTask.removeVariableLocal("tempFiles");
        
        log.info("清理任务临时数据完成 - 任务ID: {}", delegateTask.getId());
    }
    
}