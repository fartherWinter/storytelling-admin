package com.chennian.storytelling.workflow.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.Serializable;

/**
 * 流程部署DTO
 *
 * @author chennian
 */
@Data
@ApiModel("流程部署DTO")
public class ProcessDeploymentDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @ApiModelProperty(value = "部署名称", required = true)
    @NotBlank(message = "部署名称不能为空")
    private String name;

    @ApiModelProperty(value = "流程定义Key", required = true)
    @NotBlank(message = "流程定义Key不能为空")
    private String key;

    @ApiModelProperty(value = "流程定义名称")
    private String processName;

    @ApiModelProperty(value = "流程分类")
    private String category;

    @ApiModelProperty(value = "BPMN文件内容", required = true)
    @NotBlank(message = "BPMN文件内容不能为空")
    private String bpmnContent;

    @ApiModelProperty(value = "流程图文件内容")
    private String diagramContent;

    @ApiModelProperty(value = "租户ID")
    private String tenantId;

    @ApiModelProperty(value = "是否启用", required = true)
    @NotNull(message = "是否启用不能为空")
    private Boolean enabled = true;

    @ApiModelProperty(value = "描述")
    private String description;

    @ApiModelProperty(value = "版本")
    private Integer version;

    @ApiModelProperty(value = "部署时间")
    private String deploymentTime;

    @ApiModelProperty(value = "部署人")
    private String deployedBy;

}