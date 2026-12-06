package com.chennian.storytelling.workflow.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 工作流表单模板实体
 *
 * @author chennian
 */
@Data
@EqualsAndHashCode(callSuper = false)
@TableName("workflow_form_template")
public class WorkflowFormTemplate implements Serializable {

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
     * 表单名称
     */
    @TableField("form_name")
    private String formName;

    /**
     * 表单类型
     */
    @TableField("form_type")
    private String formType;

    /**
     * 表单分类
     */
    @TableField("category")
    private String category;

    /**
     * 版本号
     */
    @TableField("version")
    private Integer version;

    /**
     * 表单状态
     */
    @TableField("status")
    private String status;

    /**
     * 表单配置JSON
     */
    @TableField("form_config")
    private String formConfig;

    /**
     * 表单布局
     */
    @TableField("layout")
    private String layout;

    /**
     * 表单样式
     */
    @TableField("style")
    private String style;

    /**
     * 表单脚本
     */
    @TableField("script")
    private String script;

    /**
     * 表单权限
     */
    @TableField("permissions")
    private String permissions;

    /**
     * 验证规则
     */
    @TableField("validation_rules")
    private String validationRules;

    /**
     * 是否启用
     */
    @TableField("enabled")
    private Boolean enabled;

    /**
     * 租户ID
     */
    @TableField("tenant_id")
    private String tenantId;

    /**
     * 描述
     */
    @TableField("description")
    private String description;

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