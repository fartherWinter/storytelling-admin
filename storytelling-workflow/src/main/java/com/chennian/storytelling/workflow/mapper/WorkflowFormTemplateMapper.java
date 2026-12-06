package com.chennian.storytelling.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chennian.storytelling.workflow.entity.WorkflowFormTemplate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 工作流表单模板Mapper接口
 *
 * @author chennian
 */
@Mapper
public interface WorkflowFormTemplateMapper extends BaseMapper<WorkflowFormTemplate> {

    /**
     * 根据表单Key查询最新版本的表单模板
     */
    @Select("SELECT * FROM workflow_form_template WHERE form_key = #{formKey} AND deleted = 0 ORDER BY version DESC LIMIT 1")
    WorkflowFormTemplate selectLatestByFormKey(@Param("formKey") String formKey);

    /**
     * 根据表单Key和版本查询表单模板
     */
    @Select("SELECT * FROM workflow_form_template WHERE form_key = #{formKey} AND version = #{version} AND deleted = 0")
    WorkflowFormTemplate selectByFormKeyAndVersion(@Param("formKey") String formKey, @Param("version") Integer version);

    /**
     * 根据表单类型查询表单模板列表
     */
    @Select("SELECT * FROM workflow_form_template WHERE form_type = #{formType} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormTemplate> selectByFormType(@Param("formType") String formType);

    /**
     * 根据分类查询表单模板列表
     */
    @Select("SELECT * FROM workflow_form_template WHERE category = #{category} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormTemplate> selectByCategory(@Param("category") String category);

    /**
     * 根据租户ID查询表单模板列表
     */
    @Select("SELECT * FROM workflow_form_template WHERE tenant_id = #{tenantId} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormTemplate> selectByTenantId(@Param("tenantId") String tenantId);

    /**
     * 查询启用的表单模板列表
     */
    @Select("SELECT * FROM workflow_form_template WHERE enabled = 1 AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormTemplate> selectEnabled();

    /**
     * 根据状态查询表单模板列表
     */
    @Select("SELECT * FROM workflow_form_template WHERE status = #{status} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormTemplate> selectByStatus(@Param("status") String status);

    /**
     * 更新表单模板状态
     */
    @Update("UPDATE workflow_form_template SET status = #{status}, update_time = NOW() WHERE id = #{id}")
    int updateStatus(@Param("id") String id, @Param("status") String status);

    /**
     * 更新启用状态
     */
    @Update("UPDATE workflow_form_template SET enabled = #{enabled}, update_time = NOW() WHERE id = #{id}")
    int updateEnabled(@Param("id") String id, @Param("enabled") Boolean enabled);

    /**
     * 根据表单Key查询所有版本
     */
    @Select("SELECT * FROM workflow_form_template WHERE form_key = #{formKey} AND deleted = 0 ORDER BY version DESC")
    List<WorkflowFormTemplate> selectAllVersionsByFormKey(@Param("formKey") String formKey);

    /**
     * 查询表单模板名称是否存在
     */
    @Select("SELECT COUNT(*) FROM workflow_form_template WHERE form_name = #{formName} AND deleted = 0")
    int countByFormName(@Param("formName") String formName);

    /**
     * 查询表单Key是否存在
     */
    @Select("SELECT COUNT(*) FROM workflow_form_template WHERE form_key = #{formKey} AND deleted = 0")
    int countByFormKey(@Param("formKey") String formKey);

    /**
     * 根据创建人查询表单模板列表
     */
    @Select("SELECT * FROM workflow_form_template WHERE create_by = #{createBy} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormTemplate> selectByCreateBy(@Param("createBy") String createBy);

    /**
     * 查询表单模板统计信息
     */
    @Select("SELECT COUNT(*) as total, COUNT(CASE WHEN enabled = 1 THEN 1 END) as enabled_count, COUNT(CASE WHEN status = 'PUBLISHED' THEN 1 END) as published_count FROM workflow_form_template WHERE deleted = 0")
    WorkflowFormTemplateStatistics selectStatistics();

    /**
     * 表单模板统计信息内部类
     */
    class WorkflowFormTemplateStatistics {
        private Long total;
        private Long enabledCount;
        private Long publishedCount;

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

        public Long getPublishedCount() {
            return publishedCount;
        }

        public void setPublishedCount(Long publishedCount) {
            this.publishedCount = publishedCount;
        }
    }

}