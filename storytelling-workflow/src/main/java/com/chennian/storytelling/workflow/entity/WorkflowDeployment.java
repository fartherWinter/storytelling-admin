package com.chennian.storytelling.workflow.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 工作流部署实体
 *
 * @author chennian
 */
@Data
@EqualsAndHashCode(callSuper = false)
@TableName("workflow_deployment")
public class WorkflowDeployment implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID
     */
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private String id;

    /**
     * 部署ID
     */
    @TableField("deployment_id")
    private String deploymentId;

    /**
     * 部署名称
     */
    @TableField("deployment_name")
    private String deploymentName;

    /**
     * 流程定义ID
     */
    @TableField("process_definition_id")
    private String processDefinitionId;

    /**
     * 流程定义Key
     */
    @TableField("process_definition_key")
    private String processDefinitionKey;

    /**
     * 流程定义名称
     */
    @TableField("process_definition_name")
    private String processDefinitionName;

    /**
     * 流程分类
     */
    @TableField("category")
    private String category;

    /**
     * 版本号
     */
    @TableField("version")
    private Integer version;

    /**
     * 资源名称
     */
    @TableField("resource_name")
    private String resourceName;

    /**
     * 图片资源名称
     */
    @TableField("diagram_resource_name")
    private String diagramResourceName;

    /**
     * 部署状态
     */
    @TableField("status")
    private String status;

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
     * 部署人
     */
    @TableField("deployed_by")
    private String deployedBy;

    /**
     * 部署时间
     */
    @TableField("deployment_time")
    private LocalDateTime deploymentTime;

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