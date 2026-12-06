package com.chennian.storytelling.workflow.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import java.io.Serializable;
import java.util.Map;

/**
 * 任务完成DTO
 *
 * @author chennian
 */
@Data
@ApiModel("任务完成DTO")
public class TaskCompleteDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @ApiModelProperty(value = "任务ID", required = true)
    @NotBlank(message = "任务ID不能为空")
    private String taskId;

    @ApiModelProperty(value = "完成人ID", required = true)
    @NotBlank(message = "完成人ID不能为空")
    private String userId;

    @ApiModelProperty(value = "任务变量")
    private Map<String, Object> variables;

    @ApiModelProperty(value = "本地变量")
    private Map<String, Object> localVariables;

    @ApiModelProperty(value = "表单数据")
    private Map<String, Object> formData;

    @ApiModelProperty(value = "审批意见")
    private String comment;

    @ApiModelProperty(value = "审批结果")
    private String approvalResult;

    @ApiModelProperty(value = "下一步处理人")
    private String nextAssignee;

    @ApiModelProperty(value = "下一步候选用户")
    private String nextCandidateUsers;

    @ApiModelProperty(value = "下一步候选组")
    private String nextCandidateGroups;

    @ApiModelProperty(value = "是否提交表单")
    private Boolean submitForm = false;

    @ApiModelProperty(value = "附件列表")
    private String attachments;

}