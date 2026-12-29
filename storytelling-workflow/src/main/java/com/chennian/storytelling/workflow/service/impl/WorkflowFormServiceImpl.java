package com.chennian.storytelling.workflow.service.impl;

import com.chennian.storytelling.workflow.service.WorkflowFormService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.TaskService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 工作流表单服务实现类
 *
 * @author chennian
 */
@Slf4j
@Service
@Transactional
public class WorkflowFormServiceImpl implements WorkflowFormService {

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WorkflowDocuments documents;

    @Autowired
    private TaskService tasks;

    @Override
    public List<Map<String, Object>> getFormTemplateList(int firstResult, int maxResults) {
        return documents.list("template", null, firstResult, maxResults);
    }

    @Override
    public Map<String, Object> getFormTemplate(String templateId) {
        return documents.get("template", templateId);
    }

    @Override
    public String createFormTemplate(Map<String, Object> templateData, String userId) {
        templateData = new HashMap<>(templateData);
        String templateId = UUID.randomUUID().toString();
        templateData.put("id", templateId);
        templateData.put("createUserId", userId);
        templateData.put("createTime", new Date());
        templateData.put("updateTime", new Date());

        documents.put("template", templateId, null, templateData);

        log.info("创建表单模板: templateId={}, userId={}", templateId, userId);
        return templateId;
    }

    @Override
    public void updateFormTemplate(String templateId, Map<String, Object> templateData, String userId) {
        templateData = new HashMap<>(templateData);
        Map<String, Object> existingTemplate = documents.get("template", templateId);
        if (existingTemplate == null) {
            throw new IllegalArgumentException("表单模板不存在: " + templateId);
        }

        templateData.put("id", templateId);
        templateData.put("updateUserId", userId);
        templateData.put("updateTime", new Date());
        templateData.put("createUserId", existingTemplate.get("createUserId"));
        templateData.put("createTime", existingTemplate.get("createTime"));

        documents.put("template", templateId, null, templateData);

        log.info("更新表单模板: templateId={}, userId={}", templateId, userId);
    }

    @Override
    public void deleteFormTemplate(String templateId, String userId) {
        documents.remove("template", templateId);
        log.info("删除表单模板: templateId={}, userId={}", templateId, userId);
    }

    @Override
    public String copyFormTemplate(String templateId, String newTemplateName, String userId) {
        Map<String, Object> sourceTemplate = documents.get("template", templateId);
        if (sourceTemplate == null) {
            throw new IllegalArgumentException("源表单模板不存在: " + templateId);
        }

        Map<String, Object> newTemplate = new HashMap<>(sourceTemplate);
        newTemplate.put("name", newTemplateName);

        return createFormTemplate(newTemplate, userId);
    }

    @Override
    public Map<String, Object> getFormData(String formId) {
        return documents.get("data", formId);
    }

    @Override
    public String saveFormData(String templateId, Map<String, Object> formDataMap, String userId) {
        validateSubmission(templateId, formDataMap);
        formDataMap = new HashMap<>(formDataMap);
        formDataMap.remove("updateUserId");
        String formId = UUID.randomUUID().toString();
        formDataMap.put("id", formId);
        formDataMap.put("templateId", templateId);
        formDataMap.put("createUserId", userId);
        formDataMap.put("createTime", new Date());
        formDataMap.put("updateTime", new Date());

        documents.put("data", formId, (String) formDataMap.get("templateId"), formDataMap);

        log.info("保存表单数据: formId={}, templateId={}, userId={}", formId, templateId, userId);
        return formId;
    }

    @Override
    public void updateFormData(String formId, Map<String, Object> formDataMap, String userId) {
        Map<String, Object> existingData = documents.get("data", formId);
        if (existingData == null) {
            throw new IllegalArgumentException("表单数据不存在: " + formId);
        }

        validateSubmission((String) existingData.get("templateId"), formDataMap);
        formDataMap = new HashMap<>(formDataMap);
        formDataMap.put("id", formId);
        formDataMap.put("updateUserId", userId);
        formDataMap.put("updateTime", new Date());
        formDataMap.put("templateId", existingData.get("templateId"));
        formDataMap.put("createUserId", existingData.get("createUserId"));
        formDataMap.put("createTime", existingData.get("createTime"));

        documents.put("data", formId, (String) formDataMap.get("templateId"), formDataMap);

        log.info("更新表单数据: formId={}, userId={}", formId, userId);
    }

    @Override
    public void deleteFormData(String formId, String userId) {
        documents.remove("data", formId);
        log.info("删除表单数据: formId={}, userId={}", formId, userId);
    }

    private void validateSubmission(String templateId, Map<String, Object> value) {
        Map<String, Object> check = validateFormData(templateId, value);
        if (!Boolean.TRUE.equals(check.get("valid"))) {
            throw new IllegalArgumentException(check.get("errors").toString());
        }
    }

    @Override
    public Map<String, Object> validateFormData(String templateId, Map<String, Object> formDataMap) {
        Map<String, Object> result = new HashMap<>();
        List<String> errors = new ArrayList<>();

        Map<String, Object> template = getFormTemplate(templateId);
        if (template == null) {
            errors.add("表单模板不存在");
            result.put("valid", false);
            result.put("errors", errors);
            return result;
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> fields = (List<Map<String, Object>>) template.get("fields");
        if (fields != null) {
            for (Map<String, Object> field : fields) {
                Boolean required = (Boolean) field.get("required");
                String fieldName = (String) field.get("name");

                if (Boolean.TRUE.equals(required) &&
                    (formDataMap.get(fieldName) == null || formDataMap.get(fieldName).toString().trim().isEmpty())) {
                    errors.add("字段 " + fieldName + " 是必填项");
                }
            }
        }

        result.put("valid", errors.isEmpty());
        result.put("errors", errors);

        return result;
    }

    @Override
    public List<Map<String, Object>> getFormFieldOptions(String fieldId) {
        Map<String, Object> options = documents.get("options", fieldId);
        if (options == null) return List.of();
        return objectMapper.convertValue(options.get("items"), new com.fasterxml.jackson.core.type.TypeReference<>() {});
    }

    @Override
    public void saveFormFieldOptions(String fieldId, List<Map<String, Object>> options, String userId) {
        documents.put("options", fieldId, null, Map.of("items", options));

        log.info("保存表单字段选项: fieldId={}, optionsCount={}, userId={}", fieldId, options.size(), userId);
    }

    @Override
    public String exportFormTemplate(String templateId) {
        Map<String, Object> template = getFormTemplate(templateId);
        if (template == null) {
            throw new IllegalArgumentException("表单模板不存在: " + templateId);
        }

        try {
            return objectMapper.writeValueAsString(template);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("导出表单模板失败: " + e.getMessage());
        }
    }

    @Override
    public String importFormTemplate(String templateJson, String userId) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> templateData = objectMapper.readValue(templateJson, Map.class);

            // 移除原有的ID，创建新的模板
            templateData.remove("id");

            return createFormTemplate(templateData, userId);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("导入表单模板失败: " + e.getMessage());
        }
    }

    @Override
    public List<Map<String, Object>> getFormDefinitionList(String processDefinitionKey, int firstResult, int maxResults) {
        return documents.list("definition", processDefinitionKey, firstResult, maxResults);
    }

    @Override
    public Map<String, Object> getFormDefinition(String formDefinitionId) {
        return documents.get("definition", formDefinitionId);
    }

    @Override
    public String createOrUpdateFormDefinition(Map<String, Object> formDefinitionData, String userId) {
        formDefinitionData = new HashMap<>(formDefinitionData);
        String formDefinitionId = (String) formDefinitionData.get("id");

        if (formDefinitionId == null) {
            // 创建新的表单定义
            formDefinitionId = UUID.randomUUID().toString();
            formDefinitionData.put("id", formDefinitionId);
            formDefinitionData.put("createUserId", userId);
            formDefinitionData.put("createTime", new Date());
        } else {
            // 更新现有的表单定义
            Map<String, Object> existing = documents.get("definition", formDefinitionId);
            if (existing != null) {
                formDefinitionData.put("createUserId", existing.get("createUserId"));
                formDefinitionData.put("createTime", existing.get("createTime"));
            }
        }

        formDefinitionData.put("updateUserId", userId);
        formDefinitionData.put("updateTime", new Date());

        documents.put("definition", formDefinitionId, (String) formDefinitionData.get("processDefinitionKey"), formDefinitionData);

        log.info("创建或更新表单定义: formDefinitionId={}, userId={}", formDefinitionId, userId);
        return formDefinitionId;
    }

    @Override
    public void deleteFormDefinition(String formDefinitionId, String userId) {
        documents.remove("definition", formDefinitionId);
        log.info("删除表单定义: formDefinitionId={}, userId={}", formDefinitionId, userId);
    }

    @Override
    public Map<String, Object> getFormTemplateByTaskId(String taskId) {
        var task = tasks.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) throw new IllegalArgumentException("任务不存在");
        return task.getFormKey() == null ? null : getFormTemplate(task.getFormKey());
    }

    @Override
    public Map<String, Object> getStartFormTemplate(String processDefinitionKey) {
        // 根据流程定义Key获取启动表单模板
        for (Map<String, Object> definition : documents.list("definition", processDefinitionKey, 0, Integer.MAX_VALUE)) {
            if (processDefinitionKey.equals(definition.get("processDefinitionKey")) &&
                "start".equals(definition.get("formType"))) {
                String templateId = (String) definition.get("templateId");
                return getFormTemplate(templateId);
            }
        }
        return null;
    }

    @Override
    public List<Map<String, Object>> getFormDataHistory(String formId) {
        return documents.history(formId);
    }

    @Override
    public Map<String, Object> batchImportFormData(String templateId, List<Map<String, Object>> dataList, String userId) {
        Map<String, Object> result = new HashMap<>();
        List<String> successIds = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        for (int i = 0; i < dataList.size(); i++) {
            try {
                Map<String, Object> data = dataList.get(i);
                String formId = saveFormData(templateId, data, userId);
                successIds.add(formId);
            } catch (Exception e) {
                errors.add("第" + (i + 1) + "行数据导入失败: " + e.getMessage());
            }
        }

        result.put("successCount", successIds.size());
        result.put("errorCount", errors.size());
        result.put("successIds", successIds);
        result.put("errors", errors);

        return result;
    }

    @Override
    public List<Map<String, Object>> exportFormData(String templateId, Map<String, Object> conditions) {
        return documents.list("data", templateId, 0, Integer.MAX_VALUE).stream()
                .filter(row -> conditions == null || row.entrySet().containsAll(conditions.entrySet())).toList();
    }

    @Override
    public Map<String, Object> getFormStatistics(String templateId) {
        Map<String, Object> statistics = new HashMap<>();

        long totalCount = documents.count("data", templateId);
        statistics.put("totalCount", totalCount);
        statistics.put("templateId", templateId);

        return statistics;
    }

    @Override
    public void setFormPermissions(String templateId, Map<String, Object> permissions, String userId) {
        Map<String, Object> template = getFormTemplate(templateId);
        if (template == null) {
            throw new IllegalArgumentException("表单模板不存在: " + templateId);
        }

        template.put("permissions", permissions);
        template.put("updateUserId", userId);
        template.put("updateTime", new Date());

        documents.put("template", templateId, null, template);
        log.info("设置表单权限: templateId={}, userId={}", templateId, userId);
    }

    @Override
    public Map<String, Object> getFormPermissions(String templateId, String userId) {
        Map<String, Object> template = getFormTemplate(templateId);
        if (template == null) {
            return new HashMap<>();
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> permissions = (Map<String, Object>) template.get("permissions");
        return permissions != null ? permissions : new HashMap<>();
    }

}
