package com.chennian.storytelling.workflow.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * 表单模板DTO
 *
 * @author chennian
 */
@Data
@ApiModel("表单模板DTO")
public class FormTemplateDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @ApiModelProperty(value = "表单ID")
    private String formId;

    @ApiModelProperty(value = "表单Key", required = true)
    @NotBlank(message = "表单Key不能为空")
    private String formKey;

    @ApiModelProperty(value = "表单名称", required = true)
    @NotBlank(message = "表单名称不能为空")
    private String formName;

    @ApiModelProperty(value = "表单描述")
    private String description;

    @ApiModelProperty(value = "表单类型")
    private String formType;

    @ApiModelProperty(value = "表单分类")
    private String category;

    @ApiModelProperty(value = "表单版本")
    private Integer version;

    @ApiModelProperty(value = "表单状态")
    private String status;

    @ApiModelProperty(value = "表单配置JSON")
    private String formConfig;

    @ApiModelProperty(value = "表单字段列表")
    private List<FormFieldDTO> fields;

    @ApiModelProperty(value = "表单布局")
    private String layout;

    @ApiModelProperty(value = "表单样式")
    private String style;

    @ApiModelProperty(value = "表单脚本")
    private String script;

    @ApiModelProperty(value = "表单权限")
    private Map<String, Object> permissions;

    @ApiModelProperty(value = "表单验证规则")
    private Map<String, Object> validationRules;

    @ApiModelProperty(value = "是否启用")
    private Boolean enabled = true;

    @ApiModelProperty(value = "租户ID")
    private String tenantId;

    @ApiModelProperty(value = "创建人")
    private String createdBy;

    @ApiModelProperty(value = "创建时间")
    private String createTime;

    @ApiModelProperty(value = "更新人")
    private String updatedBy;

    @ApiModelProperty(value = "更新时间")
    private String updateTime;

    @ApiModelProperty(value = "备注")
    private String remark;

    /**
     * 表单字段DTO
     */
    @Data
    @ApiModel("表单字段DTO")
    public static class FormFieldDTO implements Serializable {

        private static final long serialVersionUID = 1L;

        @ApiModelProperty(value = "字段ID")
        private String fieldId;

        @ApiModelProperty(value = "字段名称")
        private String fieldName;

        @ApiModelProperty(value = "字段标签")
        private String fieldLabel;

        @ApiModelProperty(value = "字段类型")
        private String fieldType;

        @ApiModelProperty(value = "字段长度")
        private Integer fieldLength;

        @ApiModelProperty(value = "字段精度")
        private Integer fieldPrecision;

        @ApiModelProperty(value = "默认值")
        private Object defaultValue;

        @ApiModelProperty(value = "是否必填")
        private Boolean required = false;

        @ApiModelProperty(value = "是否只读")
        private Boolean readonly = false;

        @ApiModelProperty(value = "是否隐藏")
        private Boolean hidden = false;

        @ApiModelProperty(value = "字段描述")
        private String description;

        @ApiModelProperty(value = "字段选项")
        private List<FormFieldOptionDTO> options;

        @ApiModelProperty(value = "验证规则")
        private Map<String, Object> validationRules;

        @ApiModelProperty(value = "字段属性")
        private Map<String, Object> attributes;

        @ApiModelProperty(value = "字段样式")
        private String style;

        @ApiModelProperty(value = "字段脚本")
        private String script;

        @ApiModelProperty(value = "排序")
        private Integer sortOrder;

    }

    /**
     * 表单字段选项DTO
     */
    @Data
    @ApiModel("表单字段选项DTO")
    public static class FormFieldOptionDTO implements Serializable {

        private static final long serialVersionUID = 1L;

        @ApiModelProperty(value = "选项ID")
        private String optionId;

        @ApiModelProperty(value = "选项标签")
        private String label;

        @ApiModelProperty(value = "选项值")
        private Object value;

        @ApiModelProperty(value = "是否默认选中")
        private Boolean selected = false;

        @ApiModelProperty(value = "是否禁用")
        private Boolean disabled = false;

        @ApiModelProperty(value = "选项描述")
        private String description;

        @ApiModelProperty(value = "排序")
        private Integer sortOrder;

        @ApiModelProperty(value = "扩展属性")
        private Map<String, Object> attributes;

    }

}