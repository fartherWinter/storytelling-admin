package com.chennian.storytelling.workflow.service.impl;

import com.chennian.storytelling.workflow.service.WorkflowFormService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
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

    // 模拟数据存储，实际项目中应该使用数据库
    private final Map<String, Map<String, Object>> formTemplates = new HashMap<>();
    private final Map<String, Map<String, Object>> formData = new HashMap<>();
    private final Map<String, List<Map<String, Object>>> fieldOptions = new HashMap<>();
    private final Map<String, Map<String, Object>> formDefinitions = new HashMap<>();

    @Override
    public List<Map<String, Object>> getFormTemplateList(int firstResult, int maxResults) {
        List<Map<String, Object>> templates = new ArrayList<>(formTemplates.values());
        
        int fromIndex = Math.min(firstResult, templates.size());
        int toIndex = Math.min(firstResult + maxResults, templates.size());
        
        return templates.subList(fromIndex, toIndex);
    }

    @Override
    public Map<String, Object> getFormTemplate(String templateId) {
        return formTemplates.get(templateId);
    }

    @Override
    public String createFormTemplate(Map<String, Object> templateData, String userId) {
        String templateId = UUID.randomUUID().toString();
        templateData.put("id", templateId);
        templateData.put("createUserId", userId);
        templateData.put("createTime", new Date());
        templateData.put("updateTime", new Date());
        
        formTemplates.put(templateId, templateData);
        
        log.info("创建表单模板: templateId={}, userId={}", templateId, userId);
        return templateId;
    }

    @Override
    public void updateFormTemplate(String templateId, Map<String, Object> templateData, String userId) {
        Map<String, Object> existingTemplate = formTemplates.get(templateId);
        if (existingTemplate == null) {
            throw new RuntimeException("表单模板不存在: " + templateId);
        }
        
        templateData.put("id", templateId);
        templateData.put("updateUserId", userId);
        templateData.put("updateTime", new Date());
        templateData.put("createUserId", existingTemplate.get("createUserId"));
        templateData.put("createTime", existingTemplate.get("createTime"));
        
        formTemplates.put(templateId, templateData);
        
        log.info("更新表单模板: templateId={}, userId={}", templateId, userId);
    }

    @Override
    public void deleteFormTemplate(String templateId, String userId) {
        if (!formTemplates.containsKey(templateId)) {
            throw new RuntimeException("表单模板不存在: " + templateId);
        }
        
        formTemplates.remove(templateId);
        
        log.info("删除表单模板: templateId={}, userId={}", templateId, userId);
    }

    @Override
    public String copyFormTemplate(String templateId, String newTemplateName, String userId) {
        Map<String, Object> sourceTemplate = formTemplates.get(templateId);
        if (sourceTemplate == null) {
            throw new RuntimeException("源表单模板不存在: " + templateId);
        }
        
        Map<String, Object> newTemplate = new HashMap<>(sourceTemplate);
        newTemplate.put("name", newTemplateName);
        
        return createFormTemplate(newTemplate, userId);
    }

    @Override
    public Map<String, Object> getFormData(String formId) {
        return formData.get(formId);
    }

    @Override
    public String saveFormData(String templateId, Map<String, Object> formDataMap, String userId) {
        String formId = UUID.randomUUID().toString();
        formDataMap.put("id", formId);
        formDataMap.put("templateId", templateId);
        formDataMap.put("createUserId", userId);
        formDataMap.put("createTime", new Date());
        formDataMap.put("updateTime", new Date());
        
        formData.put(formId, formDataMap);
        
        log.info("保存表单数据: formId={}, templateId={}, userId={}", formId, templateId, userId);
        return formId;
    }

    @Override
    public void updateFormData(String formId, Map<String, Object> formDataMap, String userId) {
        Map<String, Object> existingData = formData.get(formId);
        if (existingData == null) {
            throw new RuntimeException("表单数据不存在: " + formId);
        }
        
        formDataMap.put("id", formId);
        formDataMap.put("updateUserId", userId);
        formDataMap.put("updateTime", new Date());
        formDataMap.put("templateId", existingData.get("templateId"));
        formDataMap.put("createUserId", existingData.get("createUserId"));
        formDataMap.put("createTime", existingData.get("createTime"));
        
        formData.put(formId, formDataMap);
        
        log.info("更新表单数据: formId={}, userId={}", formId, userId);
    }

    @Override
    public void deleteFormData(String formId, String userId) {
        if (!formData.containsKey(formId)) {
            throw new RuntimeException("表单数据不存在: " + formId);
        }
        
        formData.remove(formId);
        
        log.info("删除表单数据: formId={}, userId={}", formId, userId);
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
        
        // 这里可以根据模板定义进行数据验证
        // 简单示例：检查必填字段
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
        return fieldOptions.getOrDefault(fieldId, new ArrayList<>());
    }

    @Override
    public void saveFormFieldOptions(String fieldId, List<Map<String, Object>> options, String userId) {
        fieldOptions.put(fieldId, options);
        
        log.info("保存表单字段选项: fieldId={}, optionsCount={}, userId={}", fieldId, options.size(), userId);
    }

    @Override
    public String exportFormTemplate(String templateId) {
        Map<String, Object> template = getFormTemplate(templateId);
        if (template == null) {
            throw new RuntimeException("表单模板不存在: " + templateId);
        }
        
        try {
            return objectMapper.writeValueAsString(template);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("导出表单模板失败: " + e.getMessage());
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
            throw new RuntimeException("导入表单模板失败: " + e.getMessage());
        }
    }

    @Override
    public List<Map<String, Object>> getFormDefinitionList(String processDefinitionKey, int firstResult, int maxResults) {
        List<Map<String, Object>> definitions = new ArrayList<>();
        
        for (Map<String, Object> definition : formDefinitions.values()) {
            if (processDefinitionKey == null || processDefinitionKey.equals(definition.get("processDefinitionKey"))) {
                definitions.add(definition);
            }
        }
        
        int fromIndex = Math.min(firstResult, definitions.size());
        int toIndex = Math.min(firstResult + maxResults, definitions.size());
        
        return definitions.subList(fromIndex, toIndex);
    }

    @Override
    public Map<String, Object> getFormDefinition(String formDefinitionId) {
        return formDefinitions.get(formDefinitionId);
    }

    @Override
    public String createOrUpdateFormDefinition(Map<String, Object> formDefinitionData, String userId) {
        String formDefinitionId = (String) formDefinitionData.get("id");
        
        if (formDefinitionId == null) {
            // 创建新的表单定义
            formDefinitionId = UUID.randomUUID().toString();
            formDefinitionData.put("id", formDefinitionId);
            formDefinitionData.put("createUserId", userId);
            formDefinitionData.put("createTime", new Date());
        } else {
            // 更新现有的表单定义
            Map<String, Object> existing = formDefinitions.get(formDefinitionId);
            if (existing != null) {
                formDefinitionData.put("createUserId", existing.get("createUserId"));
                formDefinitionData.put("createTime", existing.get("createTime"));
            }
        }
        
        formDefinitionData.put("updateUserId", userId);
        formDefinitionData.put("updateTime", new Date());
        
        formDefinitions.put(formDefinitionId, formDefinitionData);
        
        log.info("创建或更新表单定义: formDefinitionId={}, userId={}", formDefinitionId, userId);
        return formDefinitionId;
    }

    @Override
    public void deleteFormDefinition(String formDefinitionId, String userId) {
        if (!formDefinitions.containsKey(formDefinitionId)) {
            throw new RuntimeException("表单定义不存在: " + formDefinitionId);
        }
        
        formDefinitions.remove(formDefinitionId);
        
        log.info("删除表单定义: formDefinitionId={}, userId={}", formDefinitionId, userId);
    }

    @Override
    public Map<String, Object> getFormTemplateByTaskId(String taskId) {
        // 根据任务ID获取表单模板，这里需要根据实际业务逻辑实现
        // 简单示例：返回默认模板
        return formTemplates.values().stream().findFirst().orElse(null);
    }

    @Override
    public Map<String, Object> getStartFormTemplate(String processDefinitionKey) {
        // 根据流程定义Key获取启动表单模板
        for (Map<String, Object> definition : formDefinitions.values()) {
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
        // 获取表单数据历史，这里简单返回当前数据
        Map<String, Object> currentData = getFormData(formId);
        if (currentData != null) {
            return Arrays.asList(currentData);
        }
        return new ArrayList<>();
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
        List<Map<String, Object>> result = new ArrayList<>();
        
        for (Map<String, Object> data : formData.values()) {
            if (templateId.equals(data.get("templateId"))) {
                // 这里可以根据conditions进行过滤
                result.add(data);
            }
        }
        
        return result;
    }

    @Override
    public Map<String, Object> getFormStatistics(String templateId) {
        Map<String, Object> statistics = new HashMap<>();
        
        long totalCount = formData.values().stream()
                .filter(data -> templateId.equals(data.get("templateId")))
                .count();
        
        statistics.put("totalCount", totalCount);
        statistics.put("templateId", templateId);
        
        return statistics;
    }

    @Override
    public void setFormPermissions(String templateId, Map<String, Object> permissions, String userId) {
        Map<String, Object> template = getFormTemplate(templateId);
        if (template == null) {
            throw new RuntimeException("表单模板不存在: " + templateId);
        }
        
        template.put("permissions", permissions);
        template.put("updateUserId", userId);
        template.put("updateTime", new Date());
        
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