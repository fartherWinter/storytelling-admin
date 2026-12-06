package com.chennian.storytelling.workflow.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import java.io.Serializable;
import java.util.Map;

/**
 * 流程启动DTO
 *
 * @author chennian
 */
@Data
@ApiModel("流程启动DTO")
public class ProcessStartDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @ApiModelProperty(value = "流程定义Key", required = true)
    @NotBlank(message = "流程定义Key不能为空")
    private String processDefinitionKey;

    @ApiModelProperty(value = "流程定义ID")
    private String processDefinitionId;

    @ApiModelProperty(value = "业务键")
    private String businessKey;

    @ApiModelProperty(value = "流程实例名称")
    private String processInstanceName;

    @ApiModelProperty(value = "启动用户ID", required = true)
    @NotBlank(message = "启动用户ID不能为空")
    private String startUserId;

    @ApiModelProperty(value = "流程变量")
    private Map<String, Object> variables;

    @ApiModelProperty(value = "租户ID")
    private String tenantId;

    @ApiModelProperty(value = "表单数据")
    private Map<String, Object> formData;

    @ApiModelProperty(value = "流程标题")
    private String title;

    @ApiModelProperty(value = "流程描述")
    private String description;

    @ApiModelProperty(value = "优先级")
    private Integer priority;

    @ApiModelProperty(value = "部门")
    private String department;

    @ApiModelProperty(value = "跳过第一个用户任务")
    private Boolean skipFirstUserTask = false;

    @ApiModelProperty(value = "返回变量")
    private Boolean returnVariables = false;

}