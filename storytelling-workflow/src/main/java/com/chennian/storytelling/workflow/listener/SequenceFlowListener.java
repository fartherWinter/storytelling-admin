package com.chennian.storytelling.workflow.listener;

import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.ExecutionListener;
import org.springframework.stereotype.Component;

/**
 * 序列流监听器
 *
 * @author chennian
 */
@Slf4j
@Component
public class SequenceFlowListener implements ExecutionListener {

    @Override
    public void notify(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String processInstanceId = execution.getProcessInstanceId();
        String eventName = execution.getEventName();
        
        log.info("序列流监听器触发 - 序列流ID: {}, 流程实例ID: {}, 事件: {}", 
                activityId, processInstanceId, eventName);
        
        try {
            // 记录序列流执行时间
            recordSequenceFlowExecutionTime(execution);
            
            // 记录序列流执行日志
            recordSequenceFlowExecutionLog(execution);
            
            // 处理序列流条件
            processSequenceFlowConditions(execution);
            
            // 更新流程路径
            updateProcessPath(execution);
            
            // 处理序列流变量
            processSequenceFlowVariables(execution);
            
            // 验证序列流权限
            validateSequenceFlowPermission(execution);
            
            // 发送序列流执行通知
            sendSequenceFlowExecutionNotification(execution);
            
            // 记录流程轨迹
            recordProcessTrace(execution);
            
        } catch (Exception e) {
            log.error("序列流监听器执行异常 - 序列流ID: {}, 流程实例ID: {}", activityId, processInstanceId, e);
            throw new RuntimeException("序列流监听器执行失败", e);
        }
    }
    
    /**
     * 记录序列流执行时间
     */
    private void recordSequenceFlowExecutionTime(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        long currentTime = System.currentTimeMillis();
        
        // 记录序列流开始时间
        execution.setVariable("sequenceFlow_" + activityId + "_startTime", currentTime);
        
        // 计算与上一个活动的间隔时间
        Object lastActivityEndTime = execution.getVariable("lastActivityEndTime");
        if (lastActivityEndTime != null) {
            long intervalTime = currentTime - (Long) lastActivityEndTime;
            execution.setVariable("sequenceFlow_" + activityId + "_intervalTime", intervalTime);
            log.debug("序列流间隔时间 - 序列流ID: {}, 间隔: {}ms", activityId, intervalTime);
        }
        
        log.debug("记录序列流执行时间 - 序列流ID: {}, 时间: {}", activityId, currentTime);
    }
    
    /**
     * 记录序列流执行日志
     */
    private void recordSequenceFlowExecutionLog(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String processInstanceId = execution.getProcessInstanceId();
        String processDefinitionId = execution.getProcessDefinitionId();
        
        // TODO: 实现序列流执行日志记录逻辑
        // 这里应该将日志保存到数据库或日志系统中
        
        log.info("记录序列流执行日志 - 序列流ID: {}, 流程实例ID: {}, 流程定义ID: {}", 
                activityId, processInstanceId, processDefinitionId);
        
        // 记录执行上下文
        recordExecutionContext(execution);
    }
    
    /**
     * 记录执行上下文
     */
    private void recordExecutionContext(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        
        // 记录当前执行的用户
        String currentUser = getCurrentUser(execution);
        if (currentUser != null) {
            execution.setVariable("sequenceFlow_" + activityId + "_executedBy", currentUser);
        }
        
        // 记录执行环境信息
        execution.setVariable("sequenceFlow_" + activityId + "_executionId", execution.getId());
        execution.setVariable("sequenceFlow_" + activityId + "_parentId", execution.getParentId());
        
        log.debug("记录执行上下文 - 序列流ID: {}, 执行用户: {}", activityId, currentUser);
    }
    
    /**
     * 处理序列流条件
     */
    private void processSequenceFlowConditions(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        
        // TODO: 实现序列流条件处理逻辑
        // 这里可以根据序列流的条件表达式来处理相关逻辑
        
        // 检查条件表达式
        String conditionExpression = getSequenceFlowCondition(execution);
        if (conditionExpression != null && !conditionExpression.isEmpty()) {
            boolean conditionResult = evaluateCondition(execution, conditionExpression);
            execution.setVariable("sequenceFlow_" + activityId + "_conditionResult", conditionResult);
            
            log.debug("处理序列流条件 - 序列流ID: {}, 条件: {}, 结果: {}", 
                    activityId, conditionExpression, conditionResult);
        }
        
        log.debug("处理序列流条件 - 序列流ID: {}", activityId);
    }
    
    /**
     * 更新流程路径
     */
    private void updateProcessPath(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String processInstanceId = execution.getProcessInstanceId();
        
        // 获取当前流程路径
        @SuppressWarnings("unchecked")
        java.util.List<String> processPath = (java.util.List<String>) execution.getVariable("processPath");
        if (processPath == null) {
            processPath = new java.util.ArrayList<>();
        }
        
        // 添加当前序列流到路径中
        processPath.add(activityId);
        execution.setVariable("processPath", processPath);
        
        // 更新当前位置
        execution.setVariable("currentSequenceFlow", activityId);
        execution.setVariable("pathLength", processPath.size());
        
        log.debug("更新流程路径 - 流程实例ID: {}, 当前序列流: {}, 路径长度: {}", 
                processInstanceId, activityId, processPath.size());
    }
    
    /**
     * 处理序列流变量
     */
    private void processSequenceFlowVariables(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        
        // 处理序列流特定的变量
        processFlowSpecificVariables(execution);
        
        // 传递变量到下一个活动
        propagateVariablesToNextActivity(execution);
        
        // 清理临时变量
        cleanupTemporaryVariables(execution);
        
        log.debug("处理序列流变量 - 序列流ID: {}", activityId);
    }
    
    /**
     * 处理流程特定变量
     */
    private void processFlowSpecificVariables(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        
        // 根据序列流ID设置特定变量
        if (activityId.contains("approve")) {
            execution.setVariable("flowType", "APPROVAL");
        } else if (activityId.contains("reject")) {
            execution.setVariable("flowType", "REJECTION");
        } else if (activityId.contains("return")) {
            execution.setVariable("flowType", "RETURN");
        } else {
            execution.setVariable("flowType", "NORMAL");
        }
        
        log.debug("处理流程特定变量 - 序列流ID: {}, 流程类型: {}", 
                activityId, execution.getVariable("flowType"));
    }
    
    /**
     * 传递变量到下一个活动
     */
    private void propagateVariablesToNextActivity(DelegateExecution execution) {
        // TODO: 实现变量传递逻辑
        // 这里可以根据业务需要将某些变量传递到下一个活动
        
        String activityId = execution.getCurrentActivityId();
        log.debug("传递变量到下一个活动 - 序列流ID: {}", activityId);
    }
    
    /**
     * 清理临时变量
     */
    private void cleanupTemporaryVariables(DelegateExecution execution) {
        // TODO: 实现临时变量清理逻辑
        // 清理不再需要的临时变量，避免内存泄漏
        
        String activityId = execution.getCurrentActivityId();
        log.debug("清理临时变量 - 序列流ID: {}", activityId);
    }
    
    /**
     * 验证序列流权限
     */
    private void validateSequenceFlowPermission(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String currentUser = getCurrentUser(execution);
        
        // TODO: 实现序列流权限验证逻辑
        // 这里可以验证当前用户是否有权限执行此序列流
        
        boolean hasPermission = checkSequenceFlowPermission(execution, currentUser);
        if (!hasPermission) {
            log.warn("用户无权限执行序列流 - 序列流ID: {}, 用户: {}", activityId, currentUser);
            // 可以选择抛出异常或记录警告
        }
        
        execution.setVariable("sequenceFlow_" + activityId + "_hasPermission", hasPermission);
        log.debug("验证序列流权限 - 序列流ID: {}, 用户: {}, 权限: {}", 
                activityId, currentUser, hasPermission);
    }
    
    /**
     * 发送序列流执行通知
     */
    private void sendSequenceFlowExecutionNotification(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String processInstanceId = execution.getProcessInstanceId();
        
        // TODO: 实现序列流执行通知逻辑
        // 这里可以发送邮件、短信或系统通知
        
        log.debug("发送序列流执行通知 - 序列流ID: {}, 流程实例ID: {}", activityId, processInstanceId);
    }
    
    /**
     * 记录流程轨迹
     */
    private void recordProcessTrace(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String processInstanceId = execution.getProcessInstanceId();
        long currentTime = System.currentTimeMillis();
        
        // 获取流程轨迹
        @SuppressWarnings("unchecked")
        java.util.List<java.util.Map<String, Object>> processTrace = 
                (java.util.List<java.util.Map<String, Object>>) execution.getVariable("processTrace");
        if (processTrace == null) {
            processTrace = new java.util.ArrayList<>();
        }
        
        // 创建轨迹记录
        java.util.Map<String, Object> traceRecord = new java.util.HashMap<>();
        traceRecord.put("sequenceFlowId", activityId);
        traceRecord.put("executionTime", currentTime);
        traceRecord.put("executionId", execution.getId());
        traceRecord.put("eventName", execution.getEventName());
        
        processTrace.add(traceRecord);
        execution.setVariable("processTrace", processTrace);
        
        log.debug("记录流程轨迹 - 流程实例ID: {}, 序列流ID: {}, 轨迹数量: {}", 
                processInstanceId, activityId, processTrace.size());
    }
    
    /**
     * 获取当前用户
     */
    private String getCurrentUser(DelegateExecution execution) {
        // TODO: 实现获取当前用户逻辑
        // 这里应该从安全上下文或流程变量中获取当前用户
        
        String currentUser = (String) execution.getVariable("currentUser");
        if (currentUser == null) {
            currentUser = "system"; // 默认系统用户
        }
        
        return currentUser;
    }
    
    /**
     * 获取序列流条件
     */
    private String getSequenceFlowCondition(DelegateExecution execution) {
        // TODO: 实现获取序列流条件逻辑
        // 这里应该从流程定义中获取序列流的条件表达式
        
        return (String) execution.getVariable("sequenceFlowCondition");
    }
    
    /**
     * 评估条件
     */
    private boolean evaluateCondition(DelegateExecution execution, String conditionExpression) {
        // TODO: 实现条件评估逻辑
        // 这里应该使用表达式引擎来评估条件表达式
        
        try {
            // 简单的条件评估示例
            if (conditionExpression.contains("approved")) {
                return "APPROVED".equals(execution.getVariable("approvalResult"));
            } else if (conditionExpression.contains("rejected")) {
                return "REJECTED".equals(execution.getVariable("approvalResult"));
            }
            
            return true; // 默认返回true
        } catch (Exception e) {
            log.error("条件评估失败 - 条件: {}", conditionExpression, e);
            return false;
        }
    }
    
    /**
     * 检查序列流权限
     */
    private boolean checkSequenceFlowPermission(DelegateExecution execution, String currentUser) {
        // TODO: 实现序列流权限检查逻辑
        // 这里应该根据用户角色和权限配置来检查权限
        
        if (currentUser == null || "system".equals(currentUser)) {
            return true; // 系统用户默认有权限
        }
        
        // 简单的权限检查示例
        String requiredRole = (String) execution.getVariable("requiredRole");
        String userRole = (String) execution.getVariable("userRole");
        
        if (requiredRole != null && userRole != null) {
            return requiredRole.equals(userRole);
        }
        
        return true; // 默认有权限
    }
    
}