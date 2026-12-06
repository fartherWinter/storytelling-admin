package com.chennian.storytelling.workflow.listener;

import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.ExecutionListener;
import org.springframework.stereotype.Component;

/**
 * 流程结束监听器
 *
 * @author chennian
 */
@Slf4j
@Component
public class ProcessEndListener implements ExecutionListener {

    @Override
    public void notify(DelegateExecution execution) {
        String processInstanceId = execution.getProcessInstanceId();
        String processDefinitionKey = execution.getProcessDefinitionId();
        String businessKey = execution.getProcessInstanceBusinessKey();
        
        log.info("流程结束 - 流程实例ID: {}, 流程定义Key: {}, 业务键: {}", 
                processInstanceId, processDefinitionKey, businessKey);
        
        try {
            // 设置流程结束时间
            execution.setVariable("processEndTime", System.currentTimeMillis());
            
            // 计算流程耗时
            calculateProcessDuration(execution);
            
            // 设置流程状态
            execution.setVariable("processStatus", "COMPLETED");
            
            // 记录流程结束日志
            recordProcessEndLog(execution);
            
            // 发送流程结束通知
            sendProcessEndNotification(execution);
            
            // 清理临时数据
            cleanupTemporaryData(execution);
            
            // 归档流程数据
            archiveProcessData(execution);
            
        } catch (Exception e) {
            log.error("流程结束监听器执行异常 - 流程实例ID: {}", processInstanceId, e);
            // 不抛出异常，避免影响流程正常结束
        }
    }
    
    /**
     * 计算流程耗时
     */
    private void calculateProcessDuration(DelegateExecution execution) {
        Object startTimeObj = execution.getVariable("processStartTime");
        if (startTimeObj != null) {
            long startTime = (Long) startTimeObj;
            long endTime = System.currentTimeMillis();
            long duration = endTime - startTime;
            
            execution.setVariable("processDuration", duration);
            
            log.info("流程耗时计算完成 - 流程实例ID: {}, 耗时: {}ms", 
                    execution.getProcessInstanceId(), duration);
        }
    }
    
    /**
     * 记录流程结束日志
     */
    private void recordProcessEndLog(DelegateExecution execution) {
        // TODO: 实现流程结束日志记录逻辑
        log.info("记录流程结束日志 - 流程实例ID: {}", execution.getProcessInstanceId());
    }
    
    /**
     * 发送流程结束通知
     */
    private void sendProcessEndNotification(DelegateExecution execution) {
        // TODO: 实现流程结束通知逻辑
        String processResult = (String) execution.getVariable("processResult");
        log.info("发送流程结束通知 - 流程实例ID: {}, 结果: {}", 
                execution.getProcessInstanceId(), processResult);
    }
    
    /**
     * 清理临时数据
     */
    private void cleanupTemporaryData(DelegateExecution execution) {
        // 清理临时变量
        execution.removeVariable("tempData");
        execution.removeVariable("tempFiles");
        
        log.info("清理临时数据完成 - 流程实例ID: {}", execution.getProcessInstanceId());
    }
    
    /**
     * 归档流程数据
     */
    private void archiveProcessData(DelegateExecution execution) {
        // TODO: 实现流程数据归档逻辑
        log.info("归档流程数据 - 流程实例ID: {}", execution.getProcessInstanceId());
    }
    
}