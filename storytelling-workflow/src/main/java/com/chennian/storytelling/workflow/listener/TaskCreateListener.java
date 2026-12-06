package com.chennian.storytelling.workflow.listener;

import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.TaskListener;
import org.flowable.task.service.delegate.DelegateTask;
import org.springframework.stereotype.Component;

/**
 * 任务创建监听器
 *
 * @author chennian
 */
@Slf4j
@Component
public class TaskCreateListener implements TaskListener {

    @Override
    public void notify(DelegateTask delegateTask) {
        String taskId = delegateTask.getId();
        String taskName = delegateTask.getName();
        String processInstanceId = delegateTask.getProcessInstanceId();
        String assignee = delegateTask.getAssignee();
        
        log.info("任务创建 - 任务ID: {}, 任务名称: {}, 流程实例ID: {}, 处理人: {}", 
                taskId, taskName, processInstanceId, assignee);
        
        try {
            // 设置任务创建时间
            delegateTask.setVariable("taskCreateTime", System.currentTimeMillis());
            
            // 设置任务状态
            delegateTask.setVariable("taskStatus", "CREATED");
            
            // 设置任务优先级
            setTaskPriority(delegateTask);
            
            // 设置任务到期时间
            setTaskDueDate(delegateTask);
            
            // 自动分配任务
            autoAssignTask(delegateTask);
            
            // 记录任务创建日志
            recordTaskCreateLog(delegateTask);
            
            // 发送任务创建通知
            sendTaskCreateNotification(delegateTask);
            
            // 初始化任务变量
            initializeTaskVariables(delegateTask);
            
        } catch (Exception e) {
            log.error("任务创建监听器执行异常 - 任务ID: {}", taskId, e);
            throw new RuntimeException("任务创建监听器执行失败", e);
        }
    }
    
    /**
     * 设置任务优先级
     */
    private void setTaskPriority(DelegateTask delegateTask) {
        // 从流程变量中获取优先级
        Object priorityObj = delegateTask.getVariable("priority");
        if (priorityObj != null) {
            String priority = (String) priorityObj;
            switch (priority) {
                case "HIGH":
                    delegateTask.setPriority(80);
                    break;
                case "MEDIUM":
                    delegateTask.setPriority(50);
                    break;
                case "LOW":
                    delegateTask.setPriority(20);
                    break;
                default:
                    delegateTask.setPriority(50);
            }
        } else {
            delegateTask.setPriority(50); // 默认优先级
        }
        
        log.info("设置任务优先级 - 任务ID: {}, 优先级: {}", 
                delegateTask.getId(), delegateTask.getPriority());
    }
    
    /**
     * 设置任务到期时间
     */
    private void setTaskDueDate(DelegateTask delegateTask) {
        // TODO: 根据业务规则设置任务到期时间
        // 示例：设置为创建时间后24小时
        long currentTime = System.currentTimeMillis();
        long dueTime = currentTime + 24 * 60 * 60 * 1000; // 24小时后
        delegateTask.setDueDate(new java.util.Date(dueTime));
        
        log.info("设置任务到期时间 - 任务ID: {}, 到期时间: {}", 
                delegateTask.getId(), delegateTask.getDueDate());
    }
    
    /**
     * 自动分配任务
     */
    private void autoAssignTask(DelegateTask delegateTask) {
        // 如果任务没有指定处理人，则进行自动分配
        if (delegateTask.getAssignee() == null) {
            // TODO: 实现自动分配逻辑
            String autoAssignee = getAutoAssignee(delegateTask);
            if (autoAssignee != null) {
                delegateTask.setAssignee(autoAssignee);
                log.info("自动分配任务 - 任务ID: {}, 处理人: {}", 
                        delegateTask.getId(), autoAssignee);
            }
        }
    }
    
    /**
     * 获取自动分配的处理人
     */
    private String getAutoAssignee(DelegateTask delegateTask) {
        // TODO: 实现自动分配算法
        // 可以根据部门、角色、工作量等因素进行分配
        return null;
    }
    
    /**
     * 记录任务创建日志
     */
    private void recordTaskCreateLog(DelegateTask delegateTask) {
        // TODO: 实现任务创建日志记录逻辑
        log.info("记录任务创建日志 - 任务ID: {}", delegateTask.getId());
    }
    
    /**
     * 发送任务创建通知
     */
    private void sendTaskCreateNotification(DelegateTask delegateTask) {
        // TODO: 实现任务创建通知逻辑
        String assignee = delegateTask.getAssignee();
        if (assignee != null) {
            log.info("发送任务创建通知 - 任务ID: {}, 处理人: {}", 
                    delegateTask.getId(), assignee);
        }
    }
    
    /**
     * 初始化任务变量
     */
    private void initializeTaskVariables(DelegateTask delegateTask) {
        // 设置默认任务变量
        delegateTask.setVariableLocal("taskCreatedBy", "system");
        delegateTask.setVariableLocal("taskSource", "workflow");
        
        log.info("初始化任务变量完成 - 任务ID: {}", delegateTask.getId());
    }
    
}