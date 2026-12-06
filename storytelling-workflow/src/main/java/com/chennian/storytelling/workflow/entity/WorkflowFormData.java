package com.chennian.storytelling.workflow.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 工作流表单数据实体
 *
 * @author chennian
 */
@Data
@EqualsAndHashCode(callSuper = false)
@TableName("workflow_form_data")
public class WorkflowFormData implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID
     */
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private String id;

    /**
     * 表单Key
     */
    @TableField("form_key")
    private String formKey;

    /**
     * 流程实例ID
     */
    @TableField("process_instance_id")
    private String processInstanceId;

    /**
     * 任务ID
     */
    @TableField("task_id")
    private String taskId;

    /**
     * 任务定义Key
     */
    @TableField("task_definition_key")
    private String taskDefinitionKey;

    /**
     * 业务键
     */
    @TableField("business_key")
    private String businessKey;

    /**
     * 表单数据JSON
     */
    @TableField("form_data")
    private String formData;

    /**
     * 表单状态
     */
    @TableField("status")
    private String status;

    /**
     * 提交人
     */
    @TableField("submitted_by")
    private String submittedBy;

    /**
     * 提交时间
     */
    @TableField("submit_time")
    private LocalDateTime submitTime;

    /**
     * 租户ID
     */
    @TableField("tenant_id")
    private String tenantId;

    /**
     * 版本号
     */
    @TableField("version")
    private Integer version;

    /**
     * 创建人
     */
    @TableField(value = "create_by", fill = FieldFill.INSERT)
    private String createBy;

    /**
     * 创建时间
     */
    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新人
     */
    @TableField(value = "update_by", fill = FieldFill.INSERT_UPDATE)
    private String updateBy;

    /**
     * 更新时间
     */
    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /**
     * 是否删除
     */
    @TableField("deleted")
    @TableLogic
    private Boolean deleted;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

}