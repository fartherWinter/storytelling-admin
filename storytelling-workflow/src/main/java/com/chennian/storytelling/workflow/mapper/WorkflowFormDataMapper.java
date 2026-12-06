package com.chennian.storytelling.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chennian.storytelling.workflow.entity.WorkflowFormData;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 工作流表单数据Mapper接口
 *
 * @author chennian
 */
@Mapper
public interface WorkflowFormDataMapper extends BaseMapper<WorkflowFormData> {

    /**
     * 根据流程实例ID查询表单数据列表
     */
    @Select("SELECT * FROM workflow_form_data WHERE process_instance_id = #{processInstanceId} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormData> selectByProcessInstanceId(@Param("processInstanceId") String processInstanceId);

    /**
     * 根据任务ID查询表单数据
     */
    @Select("SELECT * FROM workflow_form_data WHERE task_id = #{taskId} AND deleted = 0")
    WorkflowFormData selectByTaskId(@Param("taskId") String taskId);

    /**
     * 根据业务键查询表单数据列表
     */
    @Select("SELECT * FROM workflow_form_data WHERE business_key = #{businessKey} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormData> selectByBusinessKey(@Param("businessKey") String businessKey);

    /**
     * 根据表单Key查询表单数据列表
     */
    @Select("SELECT * FROM workflow_form_data WHERE form_key = #{formKey} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormData> selectByFormKey(@Param("formKey") String formKey);

    /**
     * 根据任务定义Key查询表单数据列表
     */
    @Select("SELECT * FROM workflow_form_data WHERE task_definition_key = #{taskDefinitionKey} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormData> selectByTaskDefinitionKey(@Param("taskDefinitionKey") String taskDefinitionKey);

    /**
     * 根据提交人查询表单数据列表
     */
    @Select("SELECT * FROM workflow_form_data WHERE submitted_by = #{submittedBy} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormData> selectBySubmittedBy(@Param("submittedBy") String submittedBy);

    /**
     * 根据状态查询表单数据列表
     */
    @Select("SELECT * FROM workflow_form_data WHERE status = #{status} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormData> selectByStatus(@Param("status") String status);

    /**
     * 根据租户ID查询表单数据列表
     */
    @Select("SELECT * FROM workflow_form_data WHERE tenant_id = #{tenantId} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormData> selectByTenantId(@Param("tenantId") String tenantId);

    /**
     * 更新表单数据状态
     */
    @Update("UPDATE workflow_form_data SET status = #{status}, update_time = NOW() WHERE id = #{id}")
    int updateStatus(@Param("id") String id, @Param("status") String status);

    /**
     * 根据流程实例ID和表单Key查询表单数据
     */
    @Select("SELECT * FROM workflow_form_data WHERE process_instance_id = #{processInstanceId} AND form_key = #{formKey} AND deleted = 0")
    WorkflowFormData selectByProcessInstanceIdAndFormKey(@Param("processInstanceId") String processInstanceId, @Param("formKey") String formKey);

    /**
     * 根据流程实例ID和任务定义Key查询表单数据
     */
    @Select("SELECT * FROM workflow_form_data WHERE process_instance_id = #{processInstanceId} AND task_definition_key = #{taskDefinitionKey} AND deleted = 0")
    WorkflowFormData selectByProcessInstanceIdAndTaskDefinitionKey(@Param("processInstanceId") String processInstanceId, @Param("taskDefinitionKey") String taskDefinitionKey);

    /**
     * 查询最新版本的表单数据
     */
    @Select("SELECT * FROM workflow_form_data WHERE process_instance_id = #{processInstanceId} AND form_key = #{formKey} AND deleted = 0 ORDER BY version DESC LIMIT 1")
    WorkflowFormData selectLatestByProcessInstanceIdAndFormKey(@Param("processInstanceId") String processInstanceId, @Param("formKey") String formKey);

    /**
     * 根据时间范围查询表单数据列表
     */
    @Select("SELECT * FROM workflow_form_data WHERE submit_time >= #{startTime} AND submit_time <= #{endTime} AND deleted = 0 ORDER BY submit_time DESC")
    List<WorkflowFormData> selectByTimeRange(@Param("startTime") String startTime, @Param("endTime") String endTime);

    /**
     * 查询表单数据统计信息
     */
    @Select("SELECT COUNT(*) as total, COUNT(CASE WHEN status = 'SUBMITTED' THEN 1 END) as submitted_count, COUNT(CASE WHEN status = 'APPROVED' THEN 1 END) as approved_count FROM workflow_form_data WHERE deleted = 0")
    WorkflowFormDataStatistics selectStatistics();

    /**
     * 根据表单Key和提交人查询表单数据列表
     */
    @Select("SELECT * FROM workflow_form_data WHERE form_key = #{formKey} AND submitted_by = #{submittedBy} AND deleted = 0 ORDER BY create_time DESC")
    List<WorkflowFormData> selectByFormKeyAndSubmittedBy(@Param("formKey") String formKey, @Param("submittedBy") String submittedBy);

    /**
     * 表单数据统计信息内部类
     */
    class WorkflowFormDataStatistics {
        private Long total;
        private Long submittedCount;
        private Long approvedCount;

        // getters and setters
        public Long getTotal() {
            return total;
        }

        public void setTotal(Long total) {
            this.total = total;
        }

        public Long getSubmittedCount() {
            return submittedCount;
        }

        public void setSubmittedCount(Long submittedCount) {
            this.submittedCount = submittedCount;
        }

        public Long getApprovedCount() {
            return approvedCount;
        }

        public void setApprovedCount(Long approvedCount) {
            this.approvedCount = approvedCount;
        }
    }

}