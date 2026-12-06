package com.chennian.storytelling.workflow.controller;

import com.chennian.storytelling.workflow.dto.WorkflowResponseDTO;
import com.chennian.storytelling.workflow.service.WorkflowService;
import com.chennian.storytelling.workflow.service.WorkflowTaskService;
import com.chennian.storytelling.workflow.util.WorkflowUtils;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

/**
 * 工作流控制器
 *
 * @author chennian
 */
@Slf4j
@RestController
@RequestMapping("/workflow")
@Api(tags = "工作流管理")
public class WorkflowController {

    @Autowired
    private WorkflowService workflowService;

    @Autowired
    private WorkflowTaskService workflowTaskService;

    @PostMapping("/deploy")
    @ApiOperation("部署流程定义")
    public WorkflowResponseDTO deployProcess(
            @ApiParam("流程定义文件") @RequestParam("file") MultipartFile file,
            @ApiParam("流程名称") @RequestParam(value = "name", required = false) String name,
            @ApiParam("流程分类") @RequestParam(value = "category", required = false) String category,
            @ApiParam("租户ID") @RequestParam(value = "tenantId", required = false) String tenantId) throws IOException {
        try (InputStream inputStream = file.getInputStream()) {
            String deploymentId = workflowService.deployProcess(name, file.getOriginalFilename(), inputStream, category, tenantId).getId();
            return WorkflowResponseDTO.success("流程部署成功", deploymentId);
        }
    }

    @PostMapping("/start")
    @ApiOperation("启动流程实例")
    public WorkflowResponseDTO startProcess(
            @ApiParam("流程定义Key") @RequestParam String processDefinitionKey,
            @ApiParam("业务Key") @RequestParam(value = "businessKey", required = false) String businessKey,
            @ApiParam("流程变量") @RequestBody(required = false) Map<String, Object> variables,
            @ApiParam("启动用户ID") @RequestParam String userId) {
        String processInstanceId = workflowService.startProcess(processDefinitionKey, businessKey, variables, userId).getId();
        return WorkflowResponseDTO.success("流程启动成功", processInstanceId);

    }

    @GetMapping("/tasks")
    @ApiOperation("查询待办任务")
    public WorkflowResponseDTO getTodoTasks(
            @ApiParam("用户ID") @RequestParam String userId,
            @ApiParam("流程定义Key") @RequestParam(value = "processDefinitionKey", required = false) String processDefinitionKey,
            @ApiParam("页码") @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @ApiParam("页大小") @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        int firstResult = WorkflowUtils.pageOffset(pageNum, pageSize);
        List<Map<String, Object>> tasks = workflowTaskService.getTaskList(userId, processDefinitionKey, "active", firstResult, pageSize)
                .stream().map(WorkflowUtils::taskToMap).toList();
        return WorkflowResponseDTO.success(tasks);

    }

    @PostMapping("/task/complete")
    @ApiOperation("完成任务")
    public WorkflowResponseDTO completeTask(
            @ApiParam("任务ID") @RequestParam String taskId,
            @ApiParam("任务变量") @RequestBody(required = false) Map<String, Object> variables,
            @ApiParam("用户ID") @RequestParam String userId,
            @ApiParam("备注") @RequestParam(value = "comment", required = false) String comment) {
        workflowTaskService.completeTask(taskId, variables, userId, comment);
        return WorkflowResponseDTO.successMessage("任务完成成功");

    }

    @PostMapping("/task/approve")
    @ApiOperation("审批通过")
    public WorkflowResponseDTO approveTask(
            @ApiParam("任务ID") @RequestParam String taskId,
            @ApiParam("任务变量") @RequestBody(required = false) Map<String, Object> variables,
            @ApiParam("用户ID") @RequestParam String userId,
            @ApiParam("审批意见") @RequestParam(value = "comment", required = false) String comment) {
        workflowService.approveTask(taskId, true, comment, variables, userId);
        return WorkflowResponseDTO.successMessage("审批通过成功");

    }

    @PostMapping("/task/reject")
    @ApiOperation("审批拒绝")
    public WorkflowResponseDTO rejectTask(
            @ApiParam("任务ID") @RequestParam String taskId,
            @ApiParam("任务变量") @RequestBody(required = false) Map<String, Object> variables,
            @ApiParam("用户ID") @RequestParam String userId,
            @ApiParam("拒绝原因") @RequestParam(value = "reason", required = false) String reason) {
        workflowService.approveTask(taskId, false, reason, variables, userId);
        return WorkflowResponseDTO.successMessage("审批拒绝成功");

    }

    @GetMapping("/instance/{processInstanceId}")
    @ApiOperation("获取流程实例")
    public WorkflowResponseDTO getProcessInstance(
            @ApiParam("流程实例ID") @PathVariable String processInstanceId) {
        Map<String, Object> processInstance = WorkflowUtils.processInstanceToMap(workflowService.getProcessInstance(processInstanceId));
        return WorkflowResponseDTO.success(processInstance);

    }

    @GetMapping("/instance/{processInstanceId}/variables")
    @ApiOperation("获取流程变量")
    public WorkflowResponseDTO getProcessVariables(
            @ApiParam("流程实例ID") @PathVariable String processInstanceId) {
        Map<String, Object> variables = workflowService.getProcessVariables(processInstanceId);
        return WorkflowResponseDTO.success(variables);

    }

    @PostMapping("/instance/{processInstanceId}/variables")
    @ApiOperation("设置流程变量")
    public WorkflowResponseDTO setProcessVariables(
            @ApiParam("流程实例ID") @PathVariable String processInstanceId,
            @ApiParam("流程变量") @RequestBody Map<String, Object> variables) {
        workflowService.setProcessVariables(processInstanceId, variables);
        return WorkflowResponseDTO.successMessage("设置流程变量成功");

    }

    @DeleteMapping("/instance/{processInstanceId}")
    @ApiOperation("终止流程实例")
    public WorkflowResponseDTO terminateProcessInstance(
            @ApiParam("流程实例ID") @PathVariable String processInstanceId,
            @ApiParam("终止原因") @RequestParam(value = "reason", required = false) String reason) {
        workflowService.deleteProcessInstance(processInstanceId, reason);
        return WorkflowResponseDTO.successMessage("流程实例终止成功");

    }

    @GetMapping("/instance/{processInstanceId}/history")
    @ApiOperation("获取流程历史")
    public WorkflowResponseDTO getProcessHistory(
            @ApiParam("流程实例ID") @PathVariable String processInstanceId) {
        List<Map<String, Object>> history = workflowService.getProcessHistory(processInstanceId)
                .stream().map(WorkflowUtils::historicTaskToMap).toList();
        return WorkflowResponseDTO.success(history);

    }

    @PostMapping("/definition/{processDefinitionId}/suspend")
    @ApiOperation("挂起流程定义")
    public WorkflowResponseDTO suspendProcessDefinition(
            @ApiParam("流程定义ID") @PathVariable String processDefinitionId) {
        workflowService.suspendProcessDefinition(processDefinitionId);
        return WorkflowResponseDTO.successMessage("流程定义挂起成功");

    }

    @PostMapping("/definition/{processDefinitionId}/activate")
    @ApiOperation("激活流程定义")
    public WorkflowResponseDTO activateProcessDefinition(
            @ApiParam("流程定义ID") @PathVariable String processDefinitionId) {
        workflowService.activateProcessDefinition(processDefinitionId);
        return WorkflowResponseDTO.successMessage("流程定义激活成功");

    }

    @PostMapping("/instance/{processInstanceId}/suspend")
    @ApiOperation("挂起流程实例")
    public WorkflowResponseDTO suspendProcessInstance(
            @ApiParam("流程实例ID") @PathVariable String processInstanceId) {
        workflowService.suspendProcessInstance(processInstanceId);
        return WorkflowResponseDTO.successMessage("流程实例挂起成功");

    }

    @PostMapping("/instance/{processInstanceId}/activate")
    @ApiOperation("激活流程实例")
    public WorkflowResponseDTO activateProcessInstance(
            @ApiParam("流程实例ID") @PathVariable String processInstanceId) {
        workflowService.activateProcessInstance(processInstanceId);
        return WorkflowResponseDTO.successMessage("流程实例激活成功");

    }

    @GetMapping("/definition/{processDefinitionId}/resource")
    @ApiOperation("获取流程定义资源")
    public void getProcessDefinitionResource(
            @ApiParam("流程定义ID") @PathVariable String processDefinitionId,
            @ApiParam("资源名称") @RequestParam String resourceName,
            HttpServletResponse response) throws IOException {
        InputStream resource = workflowService.getProcessDefinitionResource(processDefinitionId, resourceName);
        response.setContentType("application/octet-stream");
        response.setHeader("Content-Disposition", org.springframework.http.ContentDisposition.attachment()
                .filename(resourceName, java.nio.charset.StandardCharsets.UTF_8).build().toString());
        try (resource) {
            resource.transferTo(response.getOutputStream());
        }

    }

    @GetMapping("/instance/{processInstanceId}/diagram")
    @ApiOperation("获取流程图")
    public void getProcessDiagram(
            @ApiParam("流程实例ID") @PathVariable String processInstanceId,
            HttpServletResponse response) throws IOException {
        InputStream diagram = workflowService.getProcessDiagram(processInstanceId);
        response.setContentType("image/png");
        try (diagram) {
            diagram.transferTo(response.getOutputStream());
        }

    }

    @GetMapping("/instances/search")
    @ApiOperation("搜索流程实例")
    public WorkflowResponseDTO searchProcessInstances(
            @ApiParam("流程定义Key") @RequestParam(value = "processDefinitionKey", required = false) String processDefinitionKey,
            @ApiParam("业务Key") @RequestParam(value = "businessKey", required = false) String businessKey,
            @ApiParam("启动用户ID") @RequestParam(value = "startUserId", required = false) String startUserId,
            @ApiParam("流程实例状态") @RequestParam(value = "state", required = false) String state,
            @ApiParam("页码") @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @ApiParam("页大小") @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        int firstResult = WorkflowUtils.pageOffset(pageNum, pageSize);
        List<Map<String, Object>> instances = workflowService.searchProcessInstances(
                processDefinitionKey, businessKey, startUserId, state, firstResult, pageSize)
                .stream().map(WorkflowUtils::processInstanceToMap).toList();
        return WorkflowResponseDTO.success(instances);

    }

}
