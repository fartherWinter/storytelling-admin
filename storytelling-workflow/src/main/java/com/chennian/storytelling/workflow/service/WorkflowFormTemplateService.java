package com.chennian.storytelling.workflow.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chennian.storytelling.workflow.entity.WorkflowFormTemplate;
import com.chennian.storytelling.workflow.mapper.WorkflowFormTemplateMapper.WorkflowFormTemplateStatistics;

import java.util.List;
import java.util.Map;

/**
 * 工作流表单模板服务接口
 *
 * @author chennian
 */
public interface WorkflowFormTemplateService {

    /**
     * 创建表单模板
     *
     * @param formTemplate 表单模板信息
     * @return 创建的表单模板
     */
    WorkflowFormTemplate createFormTemplate(WorkflowFormTemplate formTemplate);

    /**
     * 更新表单模板
     *
     * @param formTemplate 表单模板信息
     * @return 更新的表单模板
     */
    WorkflowFormTemplate updateFormTemplate(WorkflowFormTemplate formTemplate);

    /**
     * 删除表单模板
     *
     * @param id 表单模板ID
     */
    void deleteFormTemplate(Long id);

    /**
     * 根据ID查询表单模板
     *
     * @param id 表单模板ID
     * @return 表单模板
     */
    WorkflowFormTemplate getFormTemplateById(Long id);

    /**
     * 根据表单Key查询最新版本的表单模板
     *
     * @param formKey 表单Key
     * @param tenantId 租户ID
     * @return 最新版本的表单模板
     */
    WorkflowFormTemplate getLatestFormTemplateByKey(String formKey, String tenantId);

    /**
     * 根据表单Key和版本查询表单模板
     *
     * @param formKey 表单Key
     * @param version 版本号
     * @param tenantId 租户ID
     * @return 表单模板
     */
    WorkflowFormTemplate getFormTemplateByKeyAndVersion(String formKey, Integer version, String tenantId);

    /**
     * 分页查询表单模板列表
     *
     * @param page 页码
     * @param size 每页大小
     * @param formType 表单类型
     * @param category 分类
     * @param tenantId 租户ID
     * @param status 状态
     * @param enabled 是否启用
     * @return 分页结果
     */
    Page<WorkflowFormTemplate> getFormTemplatePage(int page, int size, String formType, String category, 
                                                   String tenantId, String status, Boolean enabled);

    /**
     * 查询表单模板列表
     *
     * @param formType 表单类型
     * @param category 分类
     * @param tenantId 租户ID
     * @param status 状态
     * @param enabled 是否启用
     * @return 表单模板列表
     */
    List<WorkflowFormTemplate> getFormTemplateList(String formType, String category, String tenantId, 
                                                   String status, Boolean enabled);

    /**
     * 查询启用的表单模板列表
     *
     * @param tenantId 租户ID
     * @return 启用的表单模板列表
     */
    List<WorkflowFormTemplate> getEnabledFormTemplates(String tenantId);

    /**
     * 根据创建人查询表单模板列表
     *
     * @param createdBy 创建人
     * @param tenantId 租户ID
     * @return 表单模板列表
     */
    List<WorkflowFormTemplate> getFormTemplatesByCreator(String createdBy, String tenantId);

    /**
     * 启用表单模板
     *
     * @param id 表单模板ID
     */
    void enableFormTemplate(Long id);

    /**
     * 禁用表单模板
     *
     * @param id 表单模板ID
     */
    void disableFormTemplate(Long id);

    /**
     * 更新表单模板状态
     *
     * @param id 表单模板ID
     * @param status 状态
     */
    void updateFormTemplateStatus(Long id, String status);

    /**
     * 根据表单Key查询所有版本
     *
     * @param formKey 表单Key
     * @param tenantId 租户ID
     * @return 所有版本的表单模板列表
     */
    List<WorkflowFormTemplate> getAllVersionsByKey(String formKey, String tenantId);

    /**
     * 检查表单模板名称是否存在
     *
     * @param formName 表单名称
     * @param tenantId 租户ID
     * @param excludeId 排除的ID
     * @return 是否存在
     */
    boolean existsFormTemplateName(String formName, String tenantId, Long excludeId);

    /**
     * 检查表单Key是否存在
     *
     * @param formKey 表单Key
     * @param tenantId 租户ID
     * @param excludeId 排除的ID
     * @return 是否存在
     */
    boolean existsFormTemplateKey(String formKey, String tenantId, Long excludeId);

    /**
     * 查询表单模板统计信息
     *
     * @param tenantId 租户ID
     * @return 统计信息
     */
    WorkflowFormTemplateStatistics getFormTemplateStatistics(String tenantId);

    /**
     * 复制表单模板
     *
     * @param sourceId 源表单模板ID
     * @param newFormKey 新表单Key
     * @param newFormName 新表单名称
     * @param tenantId 租户ID
     * @return 新表单模板
     */
    WorkflowFormTemplate copyFormTemplate(Long sourceId, String newFormKey, String newFormName, String tenantId);

    /**
     * 发布表单模板新版本
     *
     * @param formKey 表单Key
     * @param formTemplate 表单模板信息
     * @return 新版本的表单模板
     */
    WorkflowFormTemplate publishNewVersion(String formKey, WorkflowFormTemplate formTemplate);

    /**
     * 预览表单模板
     *
     * @param id 表单模板ID
     * @return 预览HTML
     */
    String previewFormTemplate(Long id);

    /**
     * 验证表单模板配置
     *
     * @param formTemplate 表单模板
     * @return 验证结果
     */
    Map<String, Object> validateFormTemplate(WorkflowFormTemplate formTemplate);

    /**
     * 导出表单模板
     *
     * @param id 表单模板ID
     * @return 导出数据
     */
    Map<String, Object> exportFormTemplate(Long id);

    /**
     * 导入表单模板
     *
     * @param templateData 模板数据
     * @param tenantId 租户ID
     * @return 导入的表单模板
     */
    WorkflowFormTemplate importFormTemplate(Map<String, Object> templateData, String tenantId);

    /**
     * 批量删除表单模板
     *
     * @param ids 表单模板ID列表
     */
    void batchDeleteFormTemplates(List<Long> ids);

    /**
     * 批量启用表单模板
     *
     * @param ids 表单模板ID列表
     */
    void batchEnableFormTemplates(List<Long> ids);

    /**
     * 批量禁用表单模板
     *
     * @param ids 表单模板ID列表
     */
    void batchDisableFormTemplates(List<Long> ids);

    /**
     * 搜索表单模板
     *
     * @param keyword 关键词
     * @param tenantId 租户ID
     * @return 搜索结果
     */
    List<WorkflowFormTemplate> searchFormTemplates(String keyword, String tenantId);

    /**
     * 获取表单模板的字段列表
     *
     * @param id 表单模板ID
     * @return 字段列表
     */
    List<Map<String, Object>> getFormTemplateFields(Long id);

    /**
     * 获取表单模板的验证规则
     *
     * @param id 表单模板ID
     * @return 验证规则
     */
    Map<String, Object> getFormTemplateValidationRules(Long id);

    /**
     * 更新表单模板的验证规则
     *
     * @param id 表单模板ID
     * @param validationRules 验证规则
     */
    void updateFormTemplateValidationRules(Long id, Map<String, Object> validationRules);

    /**
     * 获取表单模板的权限配置
     *
     * @param id 表单模板ID
     * @return 权限配置
     */
    Map<String, Object> getFormTemplatePermissions(Long id);

    /**
     * 更新表单模板的权限配置
     *
     * @param id 表单模板ID
     * @param permissions 权限配置
     */
    void updateFormTemplatePermissions(Long id, Map<String, Object> permissions);

    /**
     * 生成表单模板代码
     *
     * @param id 表单模板ID
     * @param codeType 代码类型（html、vue、react等）
     * @return 生成的代码
     */
    String generateFormTemplateCode(Long id, String codeType);

    /**
     * 获取表单模板使用统计
     *
     * @param formKey 表单Key
     * @param tenantId 租户ID
     * @return 使用统计
     */
    Map<String, Object> getFormTemplateUsageStatistics(String formKey, String tenantId);

    /**
     * 清理未使用的表单模板
     *
     * @param tenantId 租户ID
     * @param days 天数（多少天未使用）
     * @return 清理数量
     */
    int cleanupUnusedFormTemplates(String tenantId, int days);

    /**
     * 同步表单模板
     *
     * @param tenantId 租户ID
     */
    void syncFormTemplates(String tenantId);

    /**
     * 获取表单模板历史版本
     *
     * @param formKey 表单Key
     * @param tenantId 租户ID
     * @return 历史版本列表
     */
    List<WorkflowFormTemplate> getFormTemplateHistory(String formKey, String tenantId);

    /**
     * 回滚到指定版本
     *
     * @param formKey 表单Key
     * @param version 版本号
     * @param tenantId 租户ID
     * @return 回滚后的表单模板
     */
    WorkflowFormTemplate rollbackToVersion(String formKey, Integer version, String tenantId);

    /**
     * 获取表单模板依赖关系
     *
     * @param formKey 表单Key
     * @param tenantId 租户ID
     * @return 依赖关系
     */
    Map<String, Object> getFormTemplateDependencies(String formKey, String tenantId);

}