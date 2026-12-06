package com.chennian.storytelling.workflow.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chennian.storytelling.workflow.entity.WorkflowDeployment;
import com.chennian.storytelling.workflow.mapper.WorkflowDeploymentMapper.WorkflowDeploymentStatistics;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 工作流部署服务接口
 *
 * @author chennian
 */
public interface WorkflowDeploymentService {

    /**
     * 部署工作流
     *
     * @param name 部署名称
     * @param category 分类
     * @param file 流程定义文件
     * @param tenantId 租户ID
     * @return 部署信息
     */
    WorkflowDeployment deployWorkflow(String name, String category, MultipartFile file, String tenantId);

    /**
     * 部署工作流（从字符串）
     *
     * @param name 部署名称
     * @param category 分类
     * @param processDefinition 流程定义XML字符串
     * @param tenantId 租户ID
     * @return 部署信息
     */
    WorkflowDeployment deployWorkflowFromString(String name, String category, String processDefinition, String tenantId);

    /**
     * 删除部署
     *
     * @param deploymentId 部署ID
     * @param cascade 是否级联删除
     */
    void deleteDeployment(String deploymentId, boolean cascade);

    /**
     * 根据部署ID查询部署信息
     *
     * @param deploymentId 部署ID
     * @return 部署信息
     */
    WorkflowDeployment getDeploymentById(String deploymentId);

    /**
     * 根据流程定义ID查询部署信息
     *
     * @param processDefinitionId 流程定义ID
     * @return 部署信息
     */
    WorkflowDeployment getDeploymentByProcessDefinitionId(String processDefinitionId);

    /**
     * 根据流程定义Key查询最新部署
     *
     * @param processDefinitionKey 流程定义Key
     * @param tenantId 租户ID
     * @return 最新部署信息
     */
    WorkflowDeployment getLatestDeploymentByKey(String processDefinitionKey, String tenantId);

    /**
     * 分页查询部署列表
     *
     * @param page 页码
     * @param size 每页大小
     * @param category 分类
     * @param tenantId 租户ID
     * @param enabled 是否启用
     * @return 分页结果
     */
    Page<WorkflowDeployment> getDeploymentPage(int page, int size, String category, String tenantId, Boolean enabled);

    /**
     * 查询部署列表
     *
     * @param category 分类
     * @param tenantId 租户ID
     * @param enabled 是否启用
     * @return 部署列表
     */
    List<WorkflowDeployment> getDeploymentList(String category, String tenantId, Boolean enabled);

    /**
     * 查询启用的部署列表
     *
     * @param tenantId 租户ID
     * @return 启用的部署列表
     */
    List<WorkflowDeployment> getEnabledDeployments(String tenantId);

    /**
     * 启用部署
     *
     * @param deploymentId 部署ID
     */
    void enableDeployment(String deploymentId);

    /**
     * 禁用部署
     *
     * @param deploymentId 部署ID
     */
    void disableDeployment(String deploymentId);

    /**
     * 更新部署状态
     *
     * @param deploymentId 部署ID
     * @param status 状态
     */
    void updateDeploymentStatus(String deploymentId, String status);

    /**
     * 根据流程定义Key查询所有版本
     *
     * @param processDefinitionKey 流程定义Key
     * @param tenantId 租户ID
     * @return 所有版本的部署列表
     */
    List<WorkflowDeployment> getAllVersionsByKey(String processDefinitionKey, String tenantId);

    /**
     * 查询部署统计信息
     *
     * @param tenantId 租户ID
     * @return 统计信息
     */
    WorkflowDeploymentStatistics getDeploymentStatistics(String tenantId);

    /**
     * 获取流程定义XML
     *
     * @param deploymentId 部署ID
     * @param resourceName 资源名称
     * @return 流程定义XML
     */
    String getProcessDefinitionXml(String deploymentId, String resourceName);

    /**
     * 获取流程图
     *
     * @param deploymentId 部署ID
     * @param resourceName 资源名称
     * @return 流程图字节数组
     */
    byte[] getProcessDiagram(String deploymentId, String resourceName);

    /**
     * 验证流程定义
     *
     * @param processDefinition 流程定义XML
     * @return 验证结果
     */
    Map<String, Object> validateProcessDefinition(String processDefinition);

    /**
     * 复制部署
     *
     * @param sourceDeploymentId 源部署ID
     * @param newName 新部署名称
     * @param tenantId 租户ID
     * @return 新部署信息
     */
    WorkflowDeployment copyDeployment(String sourceDeploymentId, String newName, String tenantId);

    /**
     * 导出部署
     *
     * @param deploymentId 部署ID
     * @return 部署文件字节数组
     */
    byte[] exportDeployment(String deploymentId);

    /**
     * 导入部署
     *
     * @param file 部署文件
     * @param tenantId 租户ID
     * @return 部署信息
     */
    WorkflowDeployment importDeployment(MultipartFile file, String tenantId);

    /**
     * 批量删除部署
     *
     * @param deploymentIds 部署ID列表
     * @param cascade 是否级联删除
     */
    void batchDeleteDeployments(List<String> deploymentIds, boolean cascade);

    /**
     * 批量启用部署
     *
     * @param deploymentIds 部署ID列表
     */
    void batchEnableDeployments(List<String> deploymentIds);

    /**
     * 批量禁用部署
     *
     * @param deploymentIds 部署ID列表
     */
    void batchDisableDeployments(List<String> deploymentIds);

    /**
     * 搜索部署
     *
     * @param keyword 关键词
     * @param tenantId 租户ID
     * @return 搜索结果
     */
    List<WorkflowDeployment> searchDeployments(String keyword, String tenantId);

    /**
     * 获取部署资源列表
     *
     * @param deploymentId 部署ID
     * @return 资源列表
     */
    List<String> getDeploymentResources(String deploymentId);

    /**
     * 获取部署资源内容
     *
     * @param deploymentId 部署ID
     * @param resourceName 资源名称
     * @return 资源内容
     */
    byte[] getDeploymentResource(String deploymentId, String resourceName);

    /**
     * 检查部署是否存在
     *
     * @param deploymentId 部署ID
     * @return 是否存在
     */
    boolean existsDeployment(String deploymentId);

    /**
     * 检查流程定义Key是否存在
     *
     * @param processDefinitionKey 流程定义Key
     * @param tenantId 租户ID
     * @return 是否存在
     */
    boolean existsProcessDefinitionKey(String processDefinitionKey, String tenantId);

    /**
     * 获取流程定义信息
     *
     * @param deploymentId 部署ID
     * @return 流程定义信息
     */
    Map<String, Object> getProcessDefinitionInfo(String deploymentId);

    /**
     * 同步部署信息
     *
     * @param tenantId 租户ID
     */
    void syncDeployments(String tenantId);

    /**
     * 清理无效部署
     *
     * @param tenantId 租户ID
     * @return 清理数量
     */
    int cleanupInvalidDeployments(String tenantId);

    /**
     * 获取部署历史
     *
     * @param processDefinitionKey 流程定义Key
     * @param tenantId 租户ID
     * @return 部署历史列表
     */
    List<WorkflowDeployment> getDeploymentHistory(String processDefinitionKey, String tenantId);

    /**
     * 回滚到指定版本
     *
     * @param processDefinitionKey 流程定义Key
     * @param version 版本号
     * @param tenantId 租户ID
     * @return 回滚后的部署信息
     */
    WorkflowDeployment rollbackToVersion(String processDefinitionKey, int version, String tenantId);

}