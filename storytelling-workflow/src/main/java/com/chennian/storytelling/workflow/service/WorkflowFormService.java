package com.chennian.storytelling.workflow.service;

import java.util.List;
import java.util.Map;

/**
 * 工作流表单服务接口
 *
 * @author chennian
 */
public interface WorkflowFormService {

    /**
     * 获取表单模板列表
     *
     * @param firstResult 起始位置
     * @param maxResults 最大结果数
     * @return 表单模板列表
     */
    List<Map<String, Object>> getFormTemplateList(int firstResult, int maxResults);

    /**
     * 根据ID获取表单模板
     *
     * @param templateId 模板ID
     * @return 表单模板
     */
    Map<String, Object> getFormTemplate(String templateId);

    /**
     * 创建表单模板
     *
     * @param templateData 模板数据
     * @param userId 用户ID
     * @return 模板ID
     */
    String createFormTemplate(Map<String, Object> templateData, String userId);

    /**
     * 更新表单模板
     *
     * @param templateId 模板ID
     * @param templateData 模板数据
     * @param userId 用户ID
     */
    void updateFormTemplate(String templateId, Map<String, Object> templateData, String userId);

    /**
     * 删除表单模板
     *
     * @param templateId 模板ID
     * @param userId 用户ID
     */
    void deleteFormTemplate(String templateId, String userId);

    /**
     * 复制表单模板
     *
     * @param templateId 源模板ID
     * @param newTemplateName 新模板名称
     * @param userId 用户ID
     * @return 新模板ID
     */
    String copyFormTemplate(String templateId, String newTemplateName, String userId);

    /**
     * 获取表单数据
     *
     * @param formId 表单ID
     * @return 表单数据
     */
    Map<String, Object> getFormData(String formId);

    /**
     * 保存表单数据
     *
     * @param templateId 模板ID
     * @param formData 表单数据
     * @param userId 用户ID
     * @return 表单ID
     */
    String saveFormData(String templateId, Map<String, Object> formData, String userId);

    /**
     * 更新表单数据
     *
     * @param formId 表单ID
     * @param formData 表单数据
     * @param userId 用户ID
     */
    void updateFormData(String formId, Map<String, Object> formData, String userId);

    /**
     * 删除表单数据
     *
     * @param formId 表单ID
     * @param userId 用户ID
     */
    void deleteFormData(String formId, String userId);

    /**
     * 验证表单数据
     *
     * @param templateId 模板ID
     * @param formData 表单数据
     * @return 验证结果
     */
    Map<String, Object> validateFormData(String templateId, Map<String, Object> formData);

    /**
     * 获取表单字段选项
     *
     * @param fieldId 字段ID
     * @return 字段选项列表
     */
    List<Map<String, Object>> getFormFieldOptions(String fieldId);

    /**
     * 保存表单字段选项
     *
     * @param fieldId 字段ID
     * @param options 选项列表
     * @param userId 用户ID
     */
    void saveFormFieldOptions(String fieldId, List<Map<String, Object>> options, String userId);

    /**
     * 导出表单模板
     *
     * @param templateId 模板ID
     * @return 模板JSON字符串
     */
    String exportFormTemplate(String templateId);

    /**
     * 导入表单模板
     *
     * @param templateJson 模板JSON字符串
     * @param userId 用户ID
     * @return 模板ID
     */
    String importFormTemplate(String templateJson, String userId);

    /**
     * 获取表单定义列表
     *
     * @param processDefinitionKey 流程定义Key
     * @param firstResult 起始位置
     * @param maxResults 最大结果数
     * @return 表单定义列表
     */
    List<Map<String, Object>> getFormDefinitionList(String processDefinitionKey, int firstResult, int maxResults);

    /**
     * 根据ID获取表单定义
     *
     * @param formDefinitionId 表单定义ID
     * @return 表单定义
     */
    Map<String, Object> getFormDefinition(String formDefinitionId);

    /**
     * 创建或更新表单定义
     *
     * @param formDefinitionData 表单定义数据
     * @param userId 用户ID
     * @return 表单定义ID
     */
    String createOrUpdateFormDefinition(Map<String, Object> formDefinitionData, String userId);

    /**
     * 删除表单定义
     *
     * @param formDefinitionId 表单定义ID
     * @param userId 用户ID
     */
    void deleteFormDefinition(String formDefinitionId, String userId);

    /**
     * 根据任务ID获取表单模板
     *
     * @param taskId 任务ID
     * @return 表单模板
     */
    Map<String, Object> getFormTemplateByTaskId(String taskId);

    /**
     * 根据流程定义Key获取启动表单模板
     *
     * @param processDefinitionKey 流程定义Key
     * @return 表单模板
     */
    Map<String, Object> getStartFormTemplate(String processDefinitionKey);

    /**
     * 获取表单数据历史
     *
     * @param formId 表单ID
     * @return 历史数据列表
     */
    List<Map<String, Object>> getFormDataHistory(String formId);

    /**
     * 批量导入表单数据
     *
     * @param templateId 模板ID
     * @param dataList 数据列表
     * @param userId 用户ID
     * @return 导入结果
     */
    Map<String, Object> batchImportFormData(String templateId, List<Map<String, Object>> dataList, String userId);

    /**
     * 导出表单数据
     *
     * @param templateId 模板ID
     * @param conditions 查询条件
     * @return 表单数据列表
     */
    List<Map<String, Object>> exportFormData(String templateId, Map<String, Object> conditions);

    /**
     * 获取表单统计信息
     *
     * @param templateId 模板ID
     * @return 统计信息
     */
    Map<String, Object> getFormStatistics(String templateId);

    /**
     * 设置表单权限
     *
     * @param templateId 模板ID
     * @param permissions 权限配置
     * @param userId 用户ID
     */
    void setFormPermissions(String templateId, Map<String, Object> permissions, String userId);

    /**
     * 获取表单权限
     *
     * @param templateId 模板ID
     * @param userId 用户ID
     * @return 权限信息
     */
    Map<String, Object> getFormPermissions(String templateId, String userId);

}