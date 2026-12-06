package com.chennian.storytelling.workflow.listener;

import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.TaskListener;
import org.flowable.task.service.delegate.DelegateTask;
import org.springframework.stereotype.Component;

/**
 * 任务删除监听器
 *
 * @author chennian
 */
@Slf4j
@Component
public class TaskDeleteListener implements TaskListener {

    @Override
    public void notify(DelegateTask delegateTask) {
        String taskId = delegateTask.getId();
        String taskName = delegateTask.getName();
        String processInstanceId = delegateTask.getProcessInstanceId();
        String assignee = delegateTask.getAssignee();
        // DelegateTask in Flowable 6.8 does not expose the engine deletion reason.
        String deleteReason = null;
        
        log.info("任务删除 - 任务ID: {}, 任务名称: {}, 流程实例ID: {}, 处理人: {}, 删除原因: {}", 
                taskId, taskName, processInstanceId, assignee, deleteReason);
        
        try {
            // 设置任务删除时间
            delegateTask.setVariable("taskDeleteTime", System.currentTimeMillis());
            
            // 记录删除原因
            recordDeleteReason(delegateTask, deleteReason);
            
            // 备份任务数据
            backupTaskData(delegateTask);
            
            // 清理任务相关数据
            cleanupTaskRelatedData(delegateTask);
            
            // 更新用户工作负载
            updateUserWorkloadOnDelete(delegateTask);
            
            // 发送任务删除通知
            sendTaskDeleteNotification(delegateTask, deleteReason);
            
            // 记录任务删除日志
            recordTaskDeleteLog(delegateTask, deleteReason);
            
            // 处理任务删除后的业务逻辑
            handlePostDeleteBusiness(delegateTask, deleteReason);
            
        } catch (Exception e) {
            log.error("任务删除监听器执行异常 - 任务ID: {}", taskId, e);
            // 不抛出异常，避免影响任务正常删除
        }
    }
    
    /**
     * 记录删除原因
     */
    private void recordDeleteReason(DelegateTask delegateTask, String deleteReason) {
        delegateTask.setVariable("taskDeleteReason", deleteReason);
        
        // 根据删除原因进行分类处理
        if ("completed".equals(deleteReason)) {
            delegateTask.setVariable("taskEndType", "COMPLETED");
        } else if ("cancelled".equals(deleteReason)) {
            delegateTask.setVariable("taskEndType", "CANCELLED");
        } else if ("terminated".equals(deleteReason)) {
            delegateTask.setVariable("taskEndType", "TERMINATED");
        } else {
            delegateTask.setVariable("taskEndType", "OTHER");
        }
        
        log.info("记录任务删除原因 - 任务ID: {}, 原因: {}, 类型: {}", 
                delegateTask.getId(), deleteReason, delegateTask.getVariable("taskEndType"));
    }
    
    /**
     * 备份任务数据
     */
    private void backupTaskData(DelegateTask delegateTask) {
        // TODO: 实现任务数据备份逻辑
        // 可以将重要的任务数据备份到历史表或归档表中
        log.info("备份任务数据 - 任务ID: {}", delegateTask.getId());
    }
    
    /**
     * 清理任务相关数据
     */
    private void cleanupTaskRelatedData(DelegateTask delegateTask) {
        // 清理任务相关的临时文件
        cleanupTaskFiles(delegateTask);
        
        // 清理任务相关的缓存
        cleanupTaskCache(delegateTask);
        
        // 清理任务相关的临时变量
        cleanupTaskVariables(delegateTask);
        
        log.info("清理任务相关数据完成 - 任务ID: {}", delegateTask.getId());
    }
    
    /**
     * 清理任务文件
     */
    private void cleanupTaskFiles(DelegateTask delegateTask) {
        // TODO: 实现任务文件清理逻辑
        log.info("清理任务文件 - 任务ID: {}", delegateTask.getId());
    }
    
    /**
     * 清理任务缓存
     */
    private void cleanupTaskCache(DelegateTask delegateTask) {
        // TODO: 实现任务缓存清理逻辑
        log.info("清理任务缓存 - 任务ID: {}", delegateTask.getId());
    }
    
    /**
     * 清理任务变量
     */
    private void cleanupTaskVariables(DelegateTask delegateTask) {
        // 清理临时变量
        delegateTask.removeVariableLocal("tempTaskData");
        delegateTask.removeVariableLocal("tempFiles");
        delegateTask.removeVariableLocal("tempCache");
        
        log.info("清理任务变量完成 - 任务ID: {}", delegateTask.getId());
    }
    
    /**
     * 更新用户工作负载（删除时）
     */
    private void updateUserWorkloadOnDelete(DelegateTask delegateTask) {
        String assignee = delegateTask.getAssignee();
        if (assignee != null) {
            // TODO: 实现用户工作负载更新逻辑
            log.info("更新用户工作负载（删除） - 用户: {}, 任务ID: {}", assignee, delegateTask.getId());
        }
    }
    
    /**
     * 发送任务删除通知
     */
    private void sendTaskDeleteNotification(DelegateTask delegateTask, String deleteReason) {
        String assignee = delegateTask.getAssignee();
        
        // 只有在特定情况下才发送通知
        if (shouldSendDeleteNotification(deleteReason)) {
            if (assignee != null) {
                // TODO: 实现删除通知逻辑
                log.info("发送任务删除通知 - 任务ID: {}, 处理人: {}, 原因: {}", 
                        delegateTask.getId(), assignee, deleteReason);
            }
            
            // 通知任务发起人
            String processStartUser = (String) delegateTask.getVariable("startUserId");
            if (processStartUser != null && !processStartUser.equals(assignee)) {
                log.info("发送任务删除通知给发起人 - 任务ID: {}, 发起人: {}, 原因: {}", 
                        delegateTask.getId(), processStartUser, deleteReason);
            }
        }
    }
    
    /**
     * 判断是否需要发送删除通知
     */
    private boolean shouldSendDeleteNotification(String deleteReason) {
        // 正常完成的任务不需要发送删除通知
        return !"completed".equals(deleteReason);
    }
    
    /**
     * 记录任务删除日志
     */
    private void recordTaskDeleteLog(DelegateTask delegateTask, String deleteReason) {
        // TODO: 实现任务删除日志记录逻辑
        log.info("记录任务删除日志 - 任务ID: {}, 删除原因: {}", delegateTask.getId(), deleteReason);
    }
    
    /**
     * 处理任务删除后的业务逻辑
     */
    private void handlePostDeleteBusiness(DelegateTask delegateTask, String deleteReason) {
        // 根据删除原因执行不同的业务逻辑
        switch (deleteReason) {
            case "completed":
                handleTaskCompleted(delegateTask);
                break;
            case "cancelled":
                handleTaskCancelled(delegateTask);
                break;
            case "terminated":
                handleTaskTerminated(delegateTask);
                break;
            default:
                handleTaskOtherDelete(delegateTask);
                break;
        }
    }
    
    /**
     * 处理任务完成
     */
    private void handleTaskCompleted(DelegateTask delegateTask) {
        log.info("处理任务完成后的业务逻辑 - 任务ID: {}", delegateTask.getId());
        // TODO: 实现任务完成后的业务逻辑
    }
    
    /**
     * 处理任务取消
     */
    private void handleTaskCancelled(DelegateTask delegateTask) {
        log.info("处理任务取消后的业务逻辑 - 任务ID: {}", delegateTask.getId());
        // TODO: 实现任务取消后的业务逻辑
    }
    
    /**
     * 处理任务终止
     */
    private void handleTaskTerminated(DelegateTask delegateTask) {
        log.info("处理任务终止后的业务逻辑 - 任务ID: {}", delegateTask.getId());
        // TODO: 实现任务终止后的业务逻辑
    }
    
    /**
     * 处理其他删除情况
     */
    private void handleTaskOtherDelete(DelegateTask delegateTask) {
        log.info("处理其他任务删除后的业务逻辑 - 任务ID: {}", delegateTask.getId());
        // TODO: 实现其他删除情况的业务逻辑
    }
    
}
