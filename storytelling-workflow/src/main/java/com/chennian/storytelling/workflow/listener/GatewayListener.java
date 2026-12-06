package com.chennian.storytelling.workflow.listener;

import lombok.extern.slf4j.Slf4j;
import com.chennian.storytelling.workflow.util.WorkflowUtils;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.ExecutionListener;
import org.springframework.stereotype.Component;

/**
 * 网关监听器
 *
 * @author chennian
 */
@Slf4j
@Component
public class GatewayListener implements ExecutionListener {

    @Override
    public void notify(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String activityName = WorkflowUtils.getActivityName(execution);
        String processInstanceId = execution.getProcessInstanceId();
        String eventName = execution.getEventName();
        
        log.info("网关监听器触发 - 活动ID: {}, 活动名称: {}, 流程实例ID: {}, 事件: {}", 
                activityId, activityName, processInstanceId, eventName);
        
        try {
            // 记录网关执行时间
            execution.setVariable("gateway_" + activityId + "_executeTime", System.currentTimeMillis());
            
            // 根据网关类型处理不同逻辑
            handleGatewayByType(execution);
            
            // 记录网关执行日志
            recordGatewayExecutionLog(execution);
            
            // 处理网关条件
            processGatewayConditions(execution);
            
            // 更新流程状态
            updateProcessStatus(execution);
            
            // 发送网关执行通知
            sendGatewayExecutionNotification(execution);
            
        } catch (Exception e) {
            log.error("网关监听器执行异常 - 活动ID: {}, 流程实例ID: {}", activityId, processInstanceId, e);
            throw new RuntimeException("网关监听器执行失败", e);
        }
    }
    
    /**
     * 根据网关类型处理不同逻辑
     */
    private void handleGatewayByType(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        
        if (activityId.contains("exclusive") || activityId.contains("Exclusive")) {
            handleExclusiveGateway(execution);
        } else if (activityId.contains("parallel") || activityId.contains("Parallel")) {
            handleParallelGateway(execution);
        } else if (activityId.contains("inclusive") || activityId.contains("Inclusive")) {
            handleInclusiveGateway(execution);
        } else if (activityId.contains("event") || activityId.contains("Event")) {
            handleEventBasedGateway(execution);
        } else {
            handleDefaultGateway(execution);
        }
    }
    
    /**
     * 处理排他网关
     */
    private void handleExclusiveGateway(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        log.info("处理排他网关 - 活动ID: {}, 流程实例ID: {}", activityId, execution.getProcessInstanceId());
        
        // 评估条件并选择路径
        String selectedPath = evaluateExclusiveConditions(execution);
        if (selectedPath != null) {
            execution.setVariable("selectedPath", selectedPath);
            execution.setVariable("gatewayDecision", "EXCLUSIVE_" + selectedPath);
        }
        
        // 记录决策结果
        recordGatewayDecision(execution, "EXCLUSIVE", selectedPath);
    }
    
    /**
     * 处理并行网关
     */
    private void handleParallelGateway(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        log.info("处理并行网关 - 活动ID: {}, 流程实例ID: {}", activityId, execution.getProcessInstanceId());
        
        String eventName = execution.getEventName();
        if ("start".equals(eventName)) {
            // 并行网关开始 - 分支
            handleParallelGatewayFork(execution);
        } else if ("end".equals(eventName)) {
            // 并行网关结束 - 汇聚
            handleParallelGatewayJoin(execution);
        }
        
        execution.setVariable("gatewayDecision", "PARALLEL_" + eventName.toUpperCase());
        recordGatewayDecision(execution, "PARALLEL", eventName);
    }
    
    /**
     * 处理包容网关
     */
    private void handleInclusiveGateway(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        log.info("处理包容网关 - 活动ID: {}, 流程实例ID: {}", activityId, execution.getProcessInstanceId());
        
        // 评估所有条件并选择满足条件的路径
        String[] selectedPaths = evaluateInclusiveConditions(execution);
        if (selectedPaths != null && selectedPaths.length > 0) {
            execution.setVariable("selectedPaths", selectedPaths);
            execution.setVariable("gatewayDecision", "INCLUSIVE_" + String.join(",", selectedPaths));
        }
        
        recordGatewayDecision(execution, "INCLUSIVE", selectedPaths != null ? String.join(",", selectedPaths) : null);
    }
    
    /**
     * 处理事件网关
     */
    private void handleEventBasedGateway(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        log.info("处理事件网关 - 活动ID: {}, 流程实例ID: {}", activityId, execution.getProcessInstanceId());
        
        // 设置事件等待状态
        execution.setVariable("waitingForEvent", true);
        execution.setVariable("gatewayDecision", "EVENT_WAITING");
        
        recordGatewayDecision(execution, "EVENT_BASED", "WAITING");
    }
    
    /**
     * 处理默认网关
     */
    private void handleDefaultGateway(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        log.info("处理默认网关 - 活动ID: {}, 流程实例ID: {}", activityId, execution.getProcessInstanceId());
        
        execution.setVariable("gatewayDecision", "DEFAULT");
        recordGatewayDecision(execution, "DEFAULT", "DEFAULT");
    }
    
    /**
     * 评估排他网关条件
     */
    private String evaluateExclusiveConditions(DelegateExecution execution) {
        // TODO: 实现排他网关条件评估逻辑
        // 这里应该根据流程变量和业务规则来决定选择哪个路径
        
        String approvalResult = (String) execution.getVariable("approvalResult");
        if ("APPROVED".equals(approvalResult)) {
            return "APPROVED_PATH";
        } else if ("REJECTED".equals(approvalResult)) {
            return "REJECTED_PATH";
        } else {
            return "DEFAULT_PATH";
        }
    }
    
    /**
     * 评估包容网关条件
     */
    private String[] evaluateInclusiveConditions(DelegateExecution execution) {
        // TODO: 实现包容网关条件评估逻辑
        // 这里应该评估所有条件，返回满足条件的路径
        
        java.util.List<String> selectedPaths = new java.util.ArrayList<>();
        
        Boolean requiresApproval = (Boolean) execution.getVariable("requiresApproval");
        Boolean requiresReview = (Boolean) execution.getVariable("requiresReview");
        Boolean requiresNotification = (Boolean) execution.getVariable("requiresNotification");
        
        if (Boolean.TRUE.equals(requiresApproval)) {
            selectedPaths.add("APPROVAL_PATH");
        }
        if (Boolean.TRUE.equals(requiresReview)) {
            selectedPaths.add("REVIEW_PATH");
        }
        if (Boolean.TRUE.equals(requiresNotification)) {
            selectedPaths.add("NOTIFICATION_PATH");
        }
        
        return selectedPaths.toArray(new String[0]);
    }
    
    /**
     * 处理并行网关分支
     */
    private void handleParallelGatewayFork(DelegateExecution execution) {
        log.info("处理并行网关分支 - 流程实例ID: {}", execution.getProcessInstanceId());
        
        // 设置并行分支数量
        execution.setVariable("parallelBranchCount", getParallelBranchCount(execution));
        execution.setVariable("parallelForkTime", System.currentTimeMillis());
    }
    
    /**
     * 处理并行网关汇聚
     */
    private void handleParallelGatewayJoin(DelegateExecution execution) {
        log.info("处理并行网关汇聚 - 流程实例ID: {}", execution.getProcessInstanceId());
        
        // 计算并行执行时间
        Object forkTimeObj = execution.getVariable("parallelForkTime");
        if (forkTimeObj != null) {
            long forkTime = (Long) forkTimeObj;
            long joinTime = System.currentTimeMillis();
            long parallelDuration = joinTime - forkTime;
            
            execution.setVariable("parallelDuration", parallelDuration);
            log.info("并行执行耗时: {}ms", parallelDuration);
        }
    }
    
    /**
     * 获取并行分支数量
     */
    private int getParallelBranchCount(DelegateExecution execution) {
        // TODO: 实现获取并行分支数量的逻辑
        // 这里应该根据流程定义来确定并行分支的数量
        return 2; // 默认返回2
    }
    
    /**
     * 记录网关执行日志
     */
    private void recordGatewayExecutionLog(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        String activityName = WorkflowUtils.getActivityName(execution);
        
        // TODO: 实现网关执行日志记录逻辑
        log.info("记录网关执行日志 - 活动ID: {}, 活动名称: {}, 流程实例ID: {}", 
                activityId, activityName, execution.getProcessInstanceId());
    }
    
    /**
     * 处理网关条件
     */
    private void processGatewayConditions(DelegateExecution execution) {
        // TODO: 实现网关条件处理逻辑
        log.info("处理网关条件 - 活动ID: {}, 流程实例ID: {}", 
                execution.getCurrentActivityId(), execution.getProcessInstanceId());
    }
    
    /**
     * 更新流程状态
     */
    private void updateProcessStatus(DelegateExecution execution) {
        String gatewayDecision = (String) execution.getVariable("gatewayDecision");
        execution.setVariable("lastGatewayDecision", gatewayDecision);
        
        log.info("更新流程状态 - 流程实例ID: {}, 网关决策: {}", 
                execution.getProcessInstanceId(), gatewayDecision);
    }
    
    /**
     * 发送网关执行通知
     */
    private void sendGatewayExecutionNotification(DelegateExecution execution) {
        // TODO: 实现网关执行通知逻辑
        log.info("发送网关执行通知 - 活动ID: {}, 流程实例ID: {}", 
                execution.getCurrentActivityId(), execution.getProcessInstanceId());
    }
    
    /**
     * 记录网关决策
     */
    private void recordGatewayDecision(DelegateExecution execution, String gatewayType, String decision) {
        String activityId = execution.getCurrentActivityId();
        
        // TODO: 实现网关决策记录逻辑
        log.info("记录网关决策 - 活动ID: {}, 网关类型: {}, 决策结果: {}, 流程实例ID: {}", 
                activityId, gatewayType, decision, execution.getProcessInstanceId());
    }
    
}