package com.chennian.storytelling.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chennian.storytelling.workflow.entity.WorkflowDeployment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 工作流部署Mapper接口
 *
 * @author chennian
 */
@Mapper
public interface WorkflowDeploymentMapper extends BaseMapper<WorkflowDeployment> {

    /**
     * 根据流程定义Key查询最新版本的部署
     */
    @Select("SELECT * FROM workflow_deployment WHERE process_definition_key = #{processDefinitionKey} AND deleted = 0 ORDER BY version DESC LIMIT 1")
    WorkflowDeployment selectLatestByProcessDefinitionKey(@Param("processDefinitionKey") String processDefinitionKey);

    /**
     * 根据部署ID查询部署信息
     */
    @Select("SELECT * FROM workflow_deployment WHERE deployment_id = #{deploymentId} AND deleted = 0")
    WorkflowDeployment selectByDeploymentId(@Param("deploymentId") String deploymentId);

    /**
     * 根据流程定义ID查询部署信息
     */
    @Select("SELECT * FROM workflow_deployment WHERE process_definition_id = #{processDefinitionId} AND deleted = 0")
    WorkflowDeployment selectByProcessDefinitionId(@Param("processDefinitionId") String processDefinitionId);

    /**
     * 根据分类查询部署列表
     */
    @Select("SELECT * FROM workflow_deployment WHERE category = #{category} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowDeployment> selectByCategory(@Param("category") String category);

    /**
     * 根据租户ID查询部署列表
     */
    @Select("SELECT * FROM workflow_deployment WHERE tenant_id = #{tenantId} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowDeployment> selectByTenantId(@Param("tenantId") String tenantId);

    /**
     * 查询启用的部署列表
     */
    @Select("SELECT * FROM workflow_deployment WHERE enabled = 1 AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowDeployment> selectEnabled();

    /**
     * 更新部署状态
     */
    @Update("UPDATE workflow_deployment SET status = #{status}, update_time = NOW() WHERE id = #{id}")
    int updateStatus(@Param("id") String id, @Param("status") String status);

    /**
     * 更新启用状态
     */
    @Update("UPDATE workflow_deployment SET enabled = #{enabled}, update_time = NOW() WHERE id = #{id}")
    int updateEnabled(@Param("id") String id, @Param("enabled") Boolean enabled);

    /**
     * 根据流程定义Key查询所有版本
     */
    @Select("SELECT * FROM workflow_deployment WHERE process_definition_key = #{processDefinitionKey} AND deleted = 0 ORDER BY version DESC")
    List<WorkflowDeployment> selectAllVersionsByProcessDefinitionKey(@Param("processDefinitionKey") String processDefinitionKey);

    /**
     * 查询部署统计信息
     */
    @Select("SELECT COUNT(*) as total, COUNT(CASE WHEN enabled = 1 THEN 1 END) as enabled_count, COUNT(CASE WHEN status = 'SUCCESS' THEN 1 END) as success_count FROM workflow_deployment WHERE deleted = 0")
    WorkflowDeploymentStatistics selectStatistics();

    /**
     * 部署统计信息内部类
     */
    class WorkflowDeploymentStatistics {
        private Long total;
        private Long enabledCount;
        private Long successCount;

        // getters and setters
        public Long getTotal() {
            return total;
        }

        public void setTotal(Long total) {
            this.total = total;
        }

        public Long getEnabledCount() {
            return enabledCount;
        }

        public void setEnabledCount(Long enabledCount) {
            this.enabledCount = enabledCount;
        }

        public Long getSuccessCount() {
            return successCount;
        }

        public void setSuccessCount(Long successCount) {
            this.successCount = successCount;
        }
    }

}