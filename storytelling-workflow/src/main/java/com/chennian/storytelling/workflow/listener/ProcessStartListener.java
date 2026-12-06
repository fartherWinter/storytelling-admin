package com.chennian.storytelling.workflow.listener;

import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.ExecutionListener;
import org.springframework.stereotype.Component;

/**
 * 流程开始监听器
 *
 * @author chennian
 */
@Slf4j
@Component
public class ProcessStartListener implements ExecutionListener {

    @Override
    public void notify(DelegateExecution execution) {
        String processInstanceId = execution.getProcessInstanceId();
        String processDefinitionKey = execution.getProcessDefinitionId();
        String businessKey = execution.getProcessInstanceBusinessKey();
        
        log.info("流程开始 - 流程实例ID: {}, 流程定义Key: {}, 业务键: {}", 
                processInstanceId, processDefinitionKey, businessKey);
        
        try {
            // 设置流程开始时间
            execution.setVariable("processStartTime", System.currentTimeMillis());
            
            // 设置流程状态
            execution.setVariable("processStatus", "RUNNING");
            
            // 记录流程启动日志
            recordProcessStartLog(execution);
            
            // 发送流程启动通知
            sendProcessStartNotification(execution);
            
            // 初始化流程变量
            initializeProcessVariables(execution);
            
        } catch (Exception e) {
            log.error("流程开始监听器执行异常 - 流程实例ID: {}", processInstanceId, e);
            throw new RuntimeException("流程开始监听器执行失败", e);
        }
    }
    
    /**
     * 记录流程启动日志
     */
    private void recordProcessStartLog(DelegateExecution execution) {
        // TODO: 实现流程启动日志记录逻辑
        log.info("记录流程启动日志 - 流程实例ID: {}", execution.getProcessInstanceId());
    }
    
    /**
     * 发送流程启动通知
     */
    private void sendProcessStartNotification(DelegateExecution execution) {
        // TODO: 实现流程启动通知逻辑
        log.info("发送流程启动通知 - 流程实例ID: {}", execution.getProcessInstanceId());
    }
    
    /**
     * 初始化流程变量
     */
    private void initializeProcessVariables(DelegateExecution execution) {
        // 设置默认变量
        if (!execution.hasVariable("priority")) {
            execution.setVariable("priority", "NORMAL");
        }
        
        if (!execution.hasVariable("category")) {
            execution.setVariable("category", "DEFAULT");
        }
        
        if (!execution.hasVariable("department")) {
            execution.setVariable("department", "UNKNOWN");
        }
        
        log.info("初始化流程变量完成 - 流程实例ID: {}", execution.getProcessInstanceId());
    }
    
}