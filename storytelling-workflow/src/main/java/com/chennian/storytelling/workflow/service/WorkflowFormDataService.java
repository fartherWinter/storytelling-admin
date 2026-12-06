package com.chennian.storytelling.workflow.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chennian.storytelling.workflow.entity.WorkflowFormData;
import com.chennian.storytelling.workflow.mapper.WorkflowFormDataMapper.WorkflowFormDataStatistics;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 工作流表单数据服务接口
 *
 * @author chennian
 */
public interface WorkflowFormDataService {

    /**
     * 保存表单数据
     *
     * @param formData 表单数据
     * @return 保存的表单数据
     */
    WorkflowFormData saveFormData(WorkflowFormData formData);

    /**
     * 更新表单数据
     *
     * @param formData 表单数据
     * @return 更新的表单数据
     */
    WorkflowFormData updateFormData(WorkflowFormData formData);

    /**
     * 删除表单数据
     *
     * @param id 表单数据ID
     */
    void deleteFormData(Long id);

    /**
     * 根据ID查询表单数据
     *
     * @param id 表单数据ID
     * @return 表单数据
     */
    WorkflowFormData getFormDataById(Long id);

    /**
     * 根据流程实例ID查询表单数据列表
     *
     * @param processInstanceId 流程实例ID
     * @return 表单数据列表
     */
    List<WorkflowFormData> getFormDataByProcessInstanceId(String processInstanceId);

    /**
     * 根据任务ID查询表单数据
     *
     * @param taskId 任务ID
     * @return 表单数据
     */
    WorkflowFormData getFormDataByTaskId(String taskId);

    /**
     * 根据业务键查询表单数据列表
     *
     * @param businessKey 业务键
     * @param tenantId 租户ID
     * @return 表单数据列表
     */
    List<WorkflowFormData> getFormDataByBusinessKey(String businessKey, String tenantId);

    /**
     * 根据表单Key查询表单数据列表
     *
     * @param formKey 表单Key
     * @param tenantId 租户ID
     * @return 表单数据列表
     */
    List<WorkflowFormData> getFormDataByFormKey(String formKey, String tenantId);

    /**
     * 根据流程实例ID和表单Key查询表单数据
     *
     * @param processInstanceId 流程实例ID
     * @param formKey 表单Key
     * @return 表单数据
     */
    WorkflowFormData getFormDataByProcessInstanceAndFormKey(String processInstanceId, String formKey);

    /**
     * 根据流程实例ID和任务定义Key查询表单数据
     *
     * @param processInstanceId 流程实例ID
     * @param taskDefinitionKey 任务定义Key
     * @return 表单数据
     */
    WorkflowFormData getFormDataByProcessInstanceAndTaskKey(String processInstanceId, String taskDefinitionKey);

    /**
     * 分页查询表单数据列表
     *
     * @param page 页码
     * @param size 每页大小
     * @param formKey 表单Key
     * @param taskDefinitionKey 任务定义Key
     * @param submittedBy 提交人
     * @param status 状态
     * @param tenantId 租户ID
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @return 分页结果
     */
    Page<WorkflowFormData> getFormDataPage(int page, int size, String formKey, String taskDefinitionKey, 
                                          String submittedBy, String status, String tenantId, 
                                          LocalDateTime startTime, LocalDateTime endTime);

    /**
     * 查询表单数据列表
     *
     * @param formKey 表单Key
     * @param taskDefinitionKey 任务定义Key
     * @param submittedBy 提交人
     * @param status 状态
     * @param tenantId 租户ID
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @return 表单数据列表
     */
    List<WorkflowFormData> getFormDataList(String formKey, String taskDefinitionKey, String submittedBy, 
                                          String status, String tenantId, LocalDateTime startTime, LocalDateTime endTime);

    /**
     * 根据提交人查询表单数据列表
     *
     * @param submittedBy 提交人
     * @param tenantId 租户ID
     * @return 表单数据列表
     */
    List<WorkflowFormData> getFormDataBySubmitter(String submittedBy, String tenantId);

    /**
     * 更新表单数据状态
     *
     * @param id 表单数据ID
     * @param status 状态
     */
    void updateFormDataStatus(Long id, String status);

    /**
     * 查询最新版本的表单数据
     *
     * @param processInstanceId 流程实例ID
     * @param formKey 表单Key
     * @return 最新版本的表单数据
     */
    WorkflowFormData getLatestFormData(String processInstanceId, String formKey);

    /**
     * 查询表单数据统计信息
     *
     * @param tenantId 租户ID
     * @return 统计信息
     */
    WorkflowFormDataStatistics getFormDataStatistics(String tenantId);

    /**
     * 根据表单Key和提交人查询表单数据列表
     *
     * @param formKey 表单Key
     * @param submittedBy 提交人
     * @param tenantId 租户ID
     * @return 表单数据列表
     */
    List<WorkflowFormData> getFormDataByFormKeyAndSubmitter(String formKey, String submittedBy, String tenantId);

    /**
     * 提交表单数据
     *
     * @param formKey 表单Key
     * @param processInstanceId 流程实例ID
     * @param taskId 任务ID
     * @param taskDefinitionKey 任务定义Key
     * @param businessKey 业务键
     * @param formDataJson 表单数据JSON
     * @param tenantId 租户ID
     * @return 提交的表单数据
     */
    WorkflowFormData submitFormData(String formKey, String processInstanceId, String taskId, 
                                   String taskDefinitionKey, String businessKey, String formDataJson, String tenantId);

    /**
     * 验证表单数据
     *
     * @param formKey 表单Key
     * @param formDataJson 表单数据JSON
     * @param tenantId 租户ID
     * @return 验证结果
     */
    Map<String, Object> validateFormData(String formKey, String formDataJson, String tenantId);

    /**
     * 解析表单数据
     *
     * @param formDataJson 表单数据JSON
     * @return 解析后的数据
     */
    Map<String, Object> parseFormData(String formDataJson);

    /**
     * 格式化表单数据
     *
     * @param formData 表单数据
     * @return 格式化后的数据
     */
    Map<String, Object> formatFormData(Map<String, Object> formData);

    /**
     * 导出表单数据
     *
     * @param formKey 表单Key
     * @param tenantId 租户ID
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @return 导出数据
     */
    List<Map<String, Object>> exportFormData(String formKey, String tenantId, LocalDateTime startTime, LocalDateTime endTime);

    /**
     * 导入表单数据
     *
     * @param formKey 表单Key
     * @param formDataList 表单数据列表
     * @param tenantId 租户ID
     * @return 导入结果
     */
    Map<String, Object> importFormData(String formKey, List<Map<String, Object>> formDataList, String tenantId);

    /**
     * 批量删除表单数据
     *
     * @param ids 表单数据ID列表
     */
    void batchDeleteFormData(List<Long> ids);

    /**
     * 批量更新表单数据状态
     *
     * @param ids 表单数据ID列表
     * @param status 状态
     */
    void batchUpdateFormDataStatus(List<Long> ids, String status);

    /**
     * 搜索表单数据
     *
     * @param keyword 关键词
     * @param tenantId 租户ID
     * @return 搜索结果
     */
    List<WorkflowFormData> searchFormData(String keyword, String tenantId);

    /**
     * 获取表单数据变更历史
     *
     * @param processInstanceId 流程实例ID
     * @param formKey 表单Key
     * @return 变更历史
     */
    List<WorkflowFormData> getFormDataHistory(String processInstanceId, String formKey);

    /**
     * 比较表单数据版本
     *
     * @param oldVersionId 旧版本ID
     * @param newVersionId 新版本ID
     * @return 比较结果
     */
    Map<String, Object> compareFormDataVersions(Long oldVersionId, Long newVersionId);

    /**
     * 恢复表单数据到指定版本
     *
     * @param processInstanceId 流程实例ID
     * @param formKey 表单Key
     * @param version 版本号
     * @return 恢复后的表单数据
     */
    WorkflowFormData restoreFormDataToVersion(String processInstanceId, String formKey, Integer version);

    /**
     * 获取表单数据摘要
     *
     * @param id 表单数据ID
     * @return 数据摘要
     */
    Map<String, Object> getFormDataSummary(Long id);

    /**
     * 获取表单数据统计报表
     *
     * @param formKey 表单Key
     * @param tenantId 租户ID
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @param groupBy 分组字段
     * @return 统计报表
     */
    List<Map<String, Object>> getFormDataStatisticsReport(String formKey, String tenantId, 
                                                          LocalDateTime startTime, LocalDateTime endTime, String groupBy);

    /**
     * 清理过期的表单数据
     *
     * @param tenantId 租户ID
     * @param days 天数（多少天前的数据）
     * @return 清理数量
     */
    int cleanupExpiredFormData(String tenantId, int days);

    /**
     * 归档表单数据
     *
     * @param tenantId 租户ID
     * @param days 天数（多少天前的数据）
     * @return 归档数量
     */
    int archiveFormData(String tenantId, int days);

    /**
     * 同步表单数据
     *
     * @param tenantId 租户ID
     */
    void syncFormData(String tenantId);

    /**
     * 检查表单数据完整性
     *
     * @param tenantId 租户ID
     * @return 检查结果
     */
    Map<String, Object> checkFormDataIntegrity(String tenantId);

    /**
     * 修复表单数据
     *
     * @param tenantId 租户ID
     * @return 修复结果
     */
    Map<String, Object> repairFormData(String tenantId);

    /**
     * 获取表单数据使用统计
     *
     * @param formKey 表单Key
     * @param tenantId 租户ID
     * @return 使用统计
     */
    Map<String, Object> getFormDataUsageStatistics(String formKey, String tenantId);

    /**
     * 获取表单字段统计
     *
     * @param formKey 表单Key
     * @param fieldName 字段名称
     * @param tenantId 租户ID
     * @return 字段统计
     */
    Map<String, Object> getFormFieldStatistics(String formKey, String fieldName, String tenantId);

    /**
     * 生成表单数据报告
     *
     * @param formKey 表单Key
     * @param tenantId 租户ID
     * @param reportType 报告类型
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @return 报告数据
     */
    Map<String, Object> generateFormDataReport(String formKey, String tenantId, String reportType, 
                                               LocalDateTime startTime, LocalDateTime endTime);

}