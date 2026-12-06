package com.chennian.storytelling.workflow.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 任务查询DTO
 *
 * @author chennian
 */
@Data
@ApiModel("任务查询DTO")
public class TaskQueryDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @ApiModelProperty(value = "任务ID")
    private String taskId;

    @ApiModelProperty(value = "任务名称")
    private String taskName;

    @ApiModelProperty(value = "任务名称模糊查询")
    private String taskNameLike;

    @ApiModelProperty(value = "任务定义Key")
    private String taskDefinitionKey;

    @ApiModelProperty(value = "任务执行人")
    private String assignee;

    @ApiModelProperty(value = "任务执行人模糊查询")
    private String assigneeLike;

    @ApiModelProperty(value = "任务所有者")
    private String owner;

    @ApiModelProperty(value = "候选用户")
    private String candidateUser;

    @ApiModelProperty(value = "候选组")
    private String candidateGroup;

    @ApiModelProperty(value = "候选组列表")
    private List<String> candidateGroups;

    @ApiModelProperty(value = "流程实例ID")
    private String processInstanceId;

    @ApiModelProperty(value = "流程定义ID")
    private String processDefinitionId;

    @ApiModelProperty(value = "流程定义Key")
    private String processDefinitionKey;

    @ApiModelProperty(value = "流程定义名称")
    private String processDefinitionName;

    @ApiModelProperty(value = "业务键")
    private String businessKey;

    @ApiModelProperty(value = "任务分类")
    private String category;

    @ApiModelProperty(value = "任务描述")
    private String description;

    @ApiModelProperty(value = "任务描述模糊查询")
    private String descriptionLike;

    @ApiModelProperty(value = "任务优先级")
    private Integer priority;

    @ApiModelProperty(value = "最小优先级")
    private Integer minPriority;

    @ApiModelProperty(value = "最大优先级")
    private Integer maxPriority;

    @ApiModelProperty(value = "创建时间开始")
    private String createTimeStart;

    @ApiModelProperty(value = "创建时间结束")
    private String createTimeEnd;

    @ApiModelProperty(value = "到期时间开始")
    private String dueDateStart;

    @ApiModelProperty(value = "到期时间结束")
    private String dueDateEnd;

    @ApiModelProperty(value = "跟进时间开始")
    private String followUpDateStart;

    @ApiModelProperty(value = "跟进时间结束")
    private String followUpDateEnd;

    @ApiModelProperty(value = "租户ID")
    private String tenantId;

    @ApiModelProperty(value = "租户ID列表")
    private List<String> tenantIds;

    @ApiModelProperty(value = "是否包含流程变量")
    private Boolean includeProcessVariables = false;

    @ApiModelProperty(value = "是否包含任务本地变量")
    private Boolean includeTaskLocalVariables = false;

    @ApiModelProperty(value = "是否只查询激活的任务")
    private Boolean active = true;

    @ApiModelProperty(value = "是否只查询挂起的任务")
    private Boolean suspended = false;

    @ApiModelProperty(value = "任务变量名")
    private String taskVariableName;

    @ApiModelProperty(value = "任务变量值")
    private Object taskVariableValue;

    @ApiModelProperty(value = "流程变量名")
    private String processVariableName;

    @ApiModelProperty(value = "流程变量值")
    private Object processVariableValue;

    @ApiModelProperty(value = "排序字段")
    private String orderBy;

    @ApiModelProperty(value = "排序方向")
    private String orderDirection = "asc";

    @ApiModelProperty(value = "页码")
    private Integer pageNum = 1;

    @ApiModelProperty(value = "页大小")
    private Integer pageSize = 20;

}