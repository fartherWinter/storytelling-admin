package com.chennian.storytelling.workflow.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.io.Serializable;
import java.util.Map;

/**
 * 工作流响应DTO
 *
 * @author chennian
 */
@Data
@ApiModel("工作流响应DTO")
public class WorkflowResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @ApiModelProperty(value = "是否成功")
    private Boolean success;

    @ApiModelProperty(value = "响应代码")
    private String code;

    @ApiModelProperty(value = "响应消息")
    private String message;

    @ApiModelProperty(value = "响应数据")
    private Object data;

    @ApiModelProperty(value = "时间戳")
    private Long timestamp;

    @ApiModelProperty(value = "请求ID")
    private String requestId;

    @ApiModelProperty(value = "扩展信息")
    private Map<String, Object> extra;

    public WorkflowResponseDTO() {
        this.timestamp = System.currentTimeMillis();
    }

    public WorkflowResponseDTO(Boolean success, String code, String message) {
        this();
        this.success = success;
        this.code = code;
        this.message = message;
    }

    public WorkflowResponseDTO(Boolean success, String code, String message, Object data) {
        this(success, code, message);
        this.data = data;
    }

    public static WorkflowResponseDTO success() {
        return new WorkflowResponseDTO(true, "200", "操作成功");
    }

    public static WorkflowResponseDTO success(Object data) {
        return new WorkflowResponseDTO(true, "200", "操作成功", data);
    }

    public static WorkflowResponseDTO successMessage(String message) {
        return new WorkflowResponseDTO(true, "200", message);
    }

    public static WorkflowResponseDTO success(String message, Object data) {
        return new WorkflowResponseDTO(true, "200", message, data);
    }

    public static WorkflowResponseDTO error(String message) {
        return new WorkflowResponseDTO(false, "500", message);
    }

    public static WorkflowResponseDTO error(String code, String message) {
        return new WorkflowResponseDTO(false, code, message);
    }

    public static WorkflowResponseDTO error(String code, String message, Object data) {
        return new WorkflowResponseDTO(false, code, message, data);
    }

}
