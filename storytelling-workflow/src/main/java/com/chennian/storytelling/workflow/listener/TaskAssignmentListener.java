package com.chennian.storytelling.workflow.listener;

import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.TaskListener;
import org.flowable.task.service.delegate.DelegateTask;
import org.springframework.stereotype.Component;

/**
 * 任务分配监听器
 *
 * @author chennian
 */
@Slf4j
@Component
public class TaskAssignmentListener implements TaskListener {

    @Override
    public void notify(DelegateTask delegateTask) {
        String taskId = delegateTask.getId();
        String taskName = delegateTask.getName();
        String processInstanceId = delegateTask.getProcessInstanceId();
        String assignee = delegateTask.getAssignee();
        String owner = delegateTask.getOwner();
        
        log.info("任务分配 - 任务ID: {}, 任务名称: {}, 流程实例ID: {}, 处理人: {}, 拥有者: {}", 
                taskId, taskName, processInstanceId, assignee, owner);
        
        try {
            // 设置任务分配时间
            delegateTask.setVariable("taskAssignTime", System.currentTimeMillis());
            
            // 记录分配历史
            recordAssignmentHistory(delegateTask);
            
            // 验证分配权限
            validateAssignmentPermission(delegateTask);
            
            // 更新任务状态
            updateTaskStatus(delegateTask);
            
            // 发送分配通知
            sendAssignmentNotification(delegateTask);
            
            // 更新用户工作负载
            updateUserWorkload(delegateTask);
            
            // 设置任务提醒
            setTaskReminder(delegateTask);
            
        } catch (Exception e) {
            log.error("任务分配监听器执行异常 - 任务ID: {}", taskId, e);
            throw new RuntimeException("任务分配监听器执行失败", e);
        }
    }
    
    /**
     * 记录分配历史
     */
    private void recordAssignmentHistory(DelegateTask delegateTask) {
        String previousAssignee = (String) delegateTask.getVariable("previousAssignee");
        String currentAssignee = delegateTask.getAssignee();
        
        // 保存之前的处理人
        if (previousAssignee == null && currentAssignee != null) {
            // 首次分配
            delegateTask.setVariable("initialAssignee", currentAssignee);
            delegateTask.setVariable("assignmentCount", 1);
        } else if (previousAssignee != null && !previousAssignee.equals(currentAssignee)) {
            // 重新分配
            Integer assignmentCount = (Integer) delegateTask.getVariable("assignmentCount");
            if (assignmentCount == null) {
                assignmentCount = 1;
            }
            delegateTask.setVariable("assignmentCount", assignmentCount + 1);
        }
        
        delegateTask.setVariable("previousAssignee", currentAssignee);
        
        log.info("记录任务分配历史 - 任务ID: {}, 之前处理人: {}, 当前处理人: {}", 
                delegateTask.getId(), previousAssignee, currentAssignee);
    }
    
    /**
     * 验证分配权限
     */
    private void validateAssignmentPermission(DelegateTask delegateTask) {
        String assignee = delegateTask.getAssignee();
        if (assignee != null) {
            // TODO: 实现权限验证逻辑
            boolean hasPermission = checkUserPermission(assignee, delegateTask);
            if (!hasPermission) {
                log.warn("用户没有处理该任务的权限 - 任务ID: {}, 用户: {}", 
                        delegateTask.getId(), assignee);
                // 可以选择抛出异常或者重新分配
                // throw new RuntimeException("用户没有处理该任务的权限");
            }
        }
    }
    
    /**
     * 检查用户权限
     */
    private boolean checkUserPermission(String userId, DelegateTask delegateTask) {
        // TODO: 实现用户权限检查逻辑
        // 可以检查用户角色、部门、权限等
        return true; // 暂时返回true
    }
    
    /**
     * 更新任务状态
     */
    private void updateTaskStatus(DelegateTask delegateTask) {
        String assignee = delegateTask.getAssignee();
        if (assignee != null) {
            delegateTask.setVariable("taskStatus", "ASSIGNED");
        } else {
            delegateTask.setVariable("taskStatus", "UNASSIGNED");
        }
        
        log.info("更新任务状态 - 任务ID: {}, 状态: {}", 
                delegateTask.getId(), delegateTask.getVariable("taskStatus"));
    }
    
    /**
     * 发送分配通知
     */
    private void sendAssignmentNotification(DelegateTask delegateTask) {
        String assignee = delegateTask.getAssignee();
        if (assignee != null) {
            // TODO: 实现分配通知逻辑
            log.info("发送任务分配通知 - 任务ID: {}, 处理人: {}", 
                    delegateTask.getId(), assignee);
            
            // 发送邮件通知
            sendEmailNotification(delegateTask, assignee);
            
            // 发送系统消息
            sendSystemMessage(delegateTask, assignee);
        }
    }
    
    /**
     * 发送邮件通知
     */
    private void sendEmailNotification(DelegateTask delegateTask, String assignee) {
        // TODO: 实现邮件通知逻辑
        log.info("发送邮件通知 - 任务ID: {}, 收件人: {}", delegateTask.getId(), assignee);
    }
    
    /**
     * 发送系统消息
     */
    private void sendSystemMessage(DelegateTask delegateTask, String assignee) {
        // TODO: 实现系统消息逻辑
        log.info("发送系统消息 - 任务ID: {}, 接收人: {}", delegateTask.getId(), assignee);
    }
    
    /**
     * 更新用户工作负载
     */
    private void updateUserWorkload(DelegateTask delegateTask) {
        String assignee = delegateTask.getAssignee();
        if (assignee != null) {
            // TODO: 实现用户工作负载更新逻辑
            log.info("更新用户工作负载 - 用户: {}, 任务ID: {}", assignee, delegateTask.getId());
        }
    }
    
    /**
     * 设置任务提醒
     */
    private void setTaskReminder(DelegateTask delegateTask) {
        String assignee = delegateTask.getAssignee();
        if (assignee != null) {
            // TODO: 实现任务提醒设置逻辑
            // 可以设置到期提醒、超时提醒等
            log.info("设置任务提醒 - 任务ID: {}, 处理人: {}", delegateTask.getId(), assignee);
        }
    }
    
}