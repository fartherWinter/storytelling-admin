package com.chennian.storytelling.workflow.controller;

import com.chennian.storytelling.workflow.dto.WorkflowResponseDTO;
import com.chennian.storytelling.workflow.service.WorkflowFormService;
import com.chennian.storytelling.workflow.util.WorkflowUtils;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 工作流表单控制器
 *
 * @author chennian
 */
@Slf4j
@RestController
@RequestMapping("/workflow/form")
@Api(tags = "工作流表单管理")
public class WorkflowFormController {

    @Autowired
    private WorkflowFormService workflowFormService;

    @GetMapping("/template/list")
    @ApiOperation("获取表单模板列表")
    public WorkflowResponseDTO getFormTemplateList(
            @ApiParam("页码") @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @ApiParam("页大小") @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        int firstResult = WorkflowUtils.pageOffset(pageNum, pageSize);
        List<Map<String, Object>> templates = workflowFormService.getFormTemplateList(firstResult, pageSize);
        return WorkflowResponseDTO.success(templates);

    }

    @GetMapping("/template/{templateId}")
    @ApiOperation("获取表单模板")
    public WorkflowResponseDTO getFormTemplate(
            @ApiParam("模板ID") @PathVariable String templateId) {
        Map<String, Object> template = workflowFormService.getFormTemplate(templateId);
        return WorkflowResponseDTO.success(template);

    }

    @PostMapping("/template")
    @ApiOperation("创建表单模板")
    public WorkflowResponseDTO createFormTemplate(
            @ApiParam("模板数据") @RequestBody Map<String, Object> templateData,
            @ApiParam("用户ID") @RequestParam String userId) {
        String templateId = workflowFormService.createFormTemplate(templateData, userId);
        return WorkflowResponseDTO.success("创建表单模板成功", templateId);

    }

    @PutMapping("/template/{templateId}")
    @ApiOperation("更新表单模板")
    public WorkflowResponseDTO updateFormTemplate(
            @ApiParam("模板ID") @PathVariable String templateId,
            @ApiParam("模板数据") @RequestBody Map<String, Object> templateData,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowFormService.updateFormTemplate(templateId, templateData, userId);
        return WorkflowResponseDTO.successMessage("更新表单模板成功");

    }

    @DeleteMapping("/template/{templateId}")
    @ApiOperation("删除表单模板")
    public WorkflowResponseDTO deleteFormTemplate(
            @ApiParam("模板ID") @PathVariable String templateId,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowFormService.deleteFormTemplate(templateId, userId);
        return WorkflowResponseDTO.successMessage("删除表单模板成功");

    }

    @PostMapping("/template/{templateId}/copy")
    @ApiOperation("复制表单模板")
    public WorkflowResponseDTO copyFormTemplate(
            @ApiParam("模板ID") @PathVariable String templateId,
            @ApiParam("新模板名称") @RequestParam String newTemplateName,
            @ApiParam("用户ID") @RequestParam String userId) {
        String newTemplateId = workflowFormService.copyFormTemplate(templateId, newTemplateName, userId);
        return WorkflowResponseDTO.success("复制表单模板成功", newTemplateId);

    }

    @GetMapping("/data/{formId}")
    @ApiOperation("获取表单数据")
    public WorkflowResponseDTO getFormData(
            @ApiParam("表单ID") @PathVariable String formId) {
        Map<String, Object> formData = workflowFormService.getFormData(formId);
        return WorkflowResponseDTO.success(formData);

    }

    @PostMapping("/data")
    @ApiOperation("保存表单数据")
    public WorkflowResponseDTO saveFormData(
            @ApiParam("模板ID") @RequestParam String templateId,
            @ApiParam("表单数据") @RequestBody Map<String, Object> formData,
            @ApiParam("用户ID") @RequestParam String userId) {
        String formId = workflowFormService.saveFormData(templateId, formData, userId);
        return WorkflowResponseDTO.success("保存表单数据成功", formId);

    }

    @PutMapping("/data/{formId}")
    @ApiOperation("更新表单数据")
    public WorkflowResponseDTO updateFormData(
            @ApiParam("表单ID") @PathVariable String formId,
            @ApiParam("表单数据") @RequestBody Map<String, Object> formData,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowFormService.updateFormData(formId, formData, userId);
        return WorkflowResponseDTO.successMessage("更新表单数据成功");

    }

    @DeleteMapping("/data/{formId}")
    @ApiOperation("删除表单数据")
    public WorkflowResponseDTO deleteFormData(
            @ApiParam("表单ID") @PathVariable String formId,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowFormService.deleteFormData(formId, userId);
        return WorkflowResponseDTO.successMessage("删除表单数据成功");

    }

    @PostMapping("/data/validate")
    @ApiOperation("验证表单数据")
    public WorkflowResponseDTO validateFormData(
            @ApiParam("模板ID") @RequestParam String templateId,
            @ApiParam("表单数据") @RequestBody Map<String, Object> formData) {
        Map<String, Object> result = workflowFormService.validateFormData(templateId, formData);
        return WorkflowResponseDTO.success(result);

    }

    @GetMapping("/field/{fieldId}/options")
    @ApiOperation("获取表单字段选项")
    public WorkflowResponseDTO getFormFieldOptions(
            @ApiParam("字段ID") @PathVariable String fieldId) {
        List<Map<String, Object>> options = workflowFormService.getFormFieldOptions(fieldId);
        return WorkflowResponseDTO.success(options);

    }

    @PostMapping("/field/{fieldId}/options")
    @ApiOperation("保存表单字段选项")
    public WorkflowResponseDTO saveFormFieldOptions(
            @ApiParam("字段ID") @PathVariable String fieldId,
            @ApiParam("选项列表") @RequestBody List<Map<String, Object>> options,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowFormService.saveFormFieldOptions(fieldId, options, userId);
        return WorkflowResponseDTO.successMessage("保存表单字段选项成功");

    }

    @GetMapping("/template/{templateId}/export")
    @ApiOperation("导出表单模板")
    public WorkflowResponseDTO exportFormTemplate(
            @ApiParam("模板ID") @PathVariable String templateId) {
        String templateJson = workflowFormService.exportFormTemplate(templateId);
        return WorkflowResponseDTO.success(templateJson);

    }

    @PostMapping("/template/import")
    @ApiOperation("导入表单模板")
    public WorkflowResponseDTO importFormTemplate(
            @ApiParam("模板JSON") @RequestParam String templateJson,
            @ApiParam("用户ID") @RequestParam String userId) {
        String templateId = workflowFormService.importFormTemplate(templateJson, userId);
        return WorkflowResponseDTO.success("导入表单模板成功", templateId);

    }

    @GetMapping("/definition/list")
    @ApiOperation("获取表单定义列表")
    public WorkflowResponseDTO getFormDefinitionList(
            @ApiParam("流程定义Key") @RequestParam(value = "processDefinitionKey", required = false) String processDefinitionKey,
            @ApiParam("页码") @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @ApiParam("页大小") @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        int firstResult = WorkflowUtils.pageOffset(pageNum, pageSize);
        List<Map<String, Object>> definitions = workflowFormService.getFormDefinitionList(
                processDefinitionKey, firstResult, pageSize);
        return WorkflowResponseDTO.success(definitions);

    }

    @GetMapping("/definition/{formDefinitionId}")
    @ApiOperation("获取表单定义")
    public WorkflowResponseDTO getFormDefinition(
            @ApiParam("表单定义ID") @PathVariable String formDefinitionId) {
        Map<String, Object> definition = workflowFormService.getFormDefinition(formDefinitionId);
        return WorkflowResponseDTO.success(definition);

    }

    @PostMapping("/definition")
    @ApiOperation("创建或更新表单定义")
    public WorkflowResponseDTO createOrUpdateFormDefinition(
            @ApiParam("表单定义数据") @RequestBody Map<String, Object> formDefinitionData,
            @ApiParam("用户ID") @RequestParam String userId) {
        String formDefinitionId = workflowFormService.createOrUpdateFormDefinition(formDefinitionData, userId);
        return WorkflowResponseDTO.success("创建或更新表单定义成功", formDefinitionId);

    }

    @DeleteMapping("/definition/{formDefinitionId}")
    @ApiOperation("删除表单定义")
    public WorkflowResponseDTO deleteFormDefinition(
            @ApiParam("表单定义ID") @PathVariable String formDefinitionId,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowFormService.deleteFormDefinition(formDefinitionId, userId);
        return WorkflowResponseDTO.successMessage("删除表单定义成功");

    }

    @GetMapping("/template/task/{taskId}")
    @ApiOperation("根据任务ID获取表单模板")
    public WorkflowResponseDTO getFormTemplateByTaskId(
            @ApiParam("任务ID") @PathVariable String taskId) {
        Map<String, Object> template = workflowFormService.getFormTemplateByTaskId(taskId);
        return WorkflowResponseDTO.success(template);

    }

    @GetMapping("/template/start/{processDefinitionKey}")
    @ApiOperation("获取启动表单模板")
    public WorkflowResponseDTO getStartFormTemplate(
            @ApiParam("流程定义Key") @PathVariable String processDefinitionKey) {
        Map<String, Object> template = workflowFormService.getStartFormTemplate(processDefinitionKey);
        return WorkflowResponseDTO.success(template);

    }

    @GetMapping("/data/{formId}/history")
    @ApiOperation("获取表单数据历史")
    public WorkflowResponseDTO getFormDataHistory(
            @ApiParam("表单ID") @PathVariable String formId) {
        List<Map<String, Object>> history = workflowFormService.getFormDataHistory(formId);
        return WorkflowResponseDTO.success(history);

    }

    @PostMapping("/data/batch/import")
    @ApiOperation("批量导入表单数据")
    public WorkflowResponseDTO batchImportFormData(
            @ApiParam("模板ID") @RequestParam String templateId,
            @ApiParam("数据列表") @RequestBody List<Map<String, Object>> dataList,
            @ApiParam("用户ID") @RequestParam String userId) {
        Map<String, Object> result = workflowFormService.batchImportFormData(templateId, dataList, userId);
        return WorkflowResponseDTO.success("批量导入表单数据完成", result);

    }

    @GetMapping("/data/export")
    @ApiOperation("导出表单数据")
    public WorkflowResponseDTO exportFormData(
            @ApiParam("模板ID") @RequestParam String templateId,
            @ApiParam("查询条件") @RequestBody(required = false) Map<String, Object> conditions) {
        List<Map<String, Object>> data = workflowFormService.exportFormData(templateId, conditions);
        return WorkflowResponseDTO.success(data);

    }

    @GetMapping("/statistics/{templateId}")
    @ApiOperation("获取表单统计")
    public WorkflowResponseDTO getFormStatistics(
            @ApiParam("模板ID") @PathVariable String templateId) {
        Map<String, Object> statistics = workflowFormService.getFormStatistics(templateId);
        return WorkflowResponseDTO.success(statistics);

    }

    @PostMapping("/template/{templateId}/permissions")
    @ApiOperation("设置表单权限")
    public WorkflowResponseDTO setFormPermissions(
            @ApiParam("模板ID") @PathVariable String templateId,
            @ApiParam("权限配置") @RequestBody Map<String, Object> permissions,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowFormService.setFormPermissions(templateId, permissions, userId);
        return WorkflowResponseDTO.successMessage("设置表单权限成功");

    }

    @GetMapping("/template/{templateId}/permissions")
    @ApiOperation("获取表单权限")
    public WorkflowResponseDTO getFormPermissions(
            @ApiParam("模板ID") @PathVariable String templateId,
            @ApiParam("用户ID") @RequestParam String userId) {
        Map<String, Object> permissions = workflowFormService.getFormPermissions(templateId, userId);
        return WorkflowResponseDTO.success(permissions);

    }

}
