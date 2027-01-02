package com.chennian.storytelling.workflow.controller;

import com.chennian.storytelling.workflow.dto.WorkflowResponseDTO;
import com.chennian.storytelling.workflow.service.WorkflowTaskService;
import com.chennian.storytelling.workflow.util.WorkflowUtils;
import org.flowable.task.api.Task;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * 工作流任务控制器
 *
 * @author chennian
 */
@Slf4j
@RestController
@RequestMapping("/workflow/task")
@Api(tags = "工作流任务管理")
public class WorkflowTaskController {

    @Autowired
    private WorkflowTaskService workflowTaskService;

    @GetMapping("/list")
    @ApiOperation("获取任务列表")
    public WorkflowResponseDTO getTaskList(
            @ApiParam("用户ID") @RequestParam(value = "userId", required = false) String userId,
            @ApiParam("流程定义Key") @RequestParam(value = "processDefinitionKey", required = false) String processDefinitionKey,
            @ApiParam("任务状态") @RequestParam(value = "taskState", required = false) String taskState,
            @ApiParam("页码") @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @ApiParam("页大小") @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        int firstResult = WorkflowUtils.pageOffset(pageNum, pageSize);
        List<Map<String, Object>> tasks = workflowTaskService.getTaskList(
                userId, processDefinitionKey, taskState, firstResult, pageSize)
                .stream().map(WorkflowUtils::taskToMap).toList();
        return WorkflowResponseDTO.success(tasks);

    }

    @GetMapping("/{taskId}")
    @ApiOperation("获取任务详情")
    public WorkflowResponseDTO getTaskDetail(
            @ApiParam("任务ID") @PathVariable String taskId) {
        Map<String, Object> task = WorkflowUtils.taskToMap(workflowTaskService.getTaskDetail(taskId));
        return WorkflowResponseDTO.success(task);

    }

    @PostMapping("/{taskId}/priority")
    @ApiOperation("设置任务优先级")
    public WorkflowResponseDTO setTaskPriority(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("优先级") @RequestParam int priority,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowTaskService.setTaskPriority(taskId, priority);
        return WorkflowResponseDTO.successMessage("设置任务优先级成功");

    }

    @PostMapping("/{taskId}/claim")
    @ApiOperation("认领任务")
    public WorkflowResponseDTO claimTask(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowTaskService.claimTask(taskId, userId);
        return WorkflowResponseDTO.successMessage("认领任务成功");

    }

    @PostMapping("/{taskId}/complete")
    @ApiOperation("完成任务")
    public WorkflowResponseDTO completeTask(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("任务变量") @RequestBody(required = false) Map<String, Object> variables,
            @ApiParam("用户ID") @RequestParam String userId,
            @ApiParam("备注") @RequestParam(value = "comment", required = false) String comment) {
        workflowTaskService.completeTask(taskId, variables, userId, comment);
        return WorkflowResponseDTO.successMessage("完成任务成功");

    }

    @PostMapping("/{taskId}/transfer")
    @ApiOperation("转办任务")
    public WorkflowResponseDTO transferTask(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("转办给用户ID") @RequestParam String transferUserId,
            @ApiParam("转办人ID") @RequestParam String userId,
            @ApiParam("转办原因") @RequestParam(value = "reason", required = false) String reason) {
        workflowTaskService.transferTask(taskId, transferUserId, userId, reason);
        return WorkflowResponseDTO.successMessage("转办任务成功");

    }

    @PostMapping("/{taskId}/delegate")
    @ApiOperation("委派任务")
    public WorkflowResponseDTO delegateTask(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("被委派人ID") @RequestParam String delegateUserId,
            @ApiParam("委派人ID") @RequestParam String userId,
            @ApiParam("委派原因") @RequestParam(value = "reason", required = false) String reason) {
        workflowTaskService.delegateTask(taskId, delegateUserId, userId, reason);
        return WorkflowResponseDTO.successMessage("委派任务成功");

    }

    @PostMapping("/{taskId}/return")
    @ApiOperation("退回任务")
    public WorkflowResponseDTO returnTask(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("退回到节点ID") @RequestParam String targetActivityId,
            @ApiParam("用户ID") @RequestParam String userId,
            @ApiParam("退回原因") @RequestParam(value = "reason", required = false) String reason) {
        workflowTaskService.returnTask(taskId, targetActivityId, reason, userId);
        return WorkflowResponseDTO.successMessage("退回任务成功");

    }

    @GetMapping("/statistics")
    @ApiOperation("获取任务统计")
    public WorkflowResponseDTO getTaskStatistics(
            @ApiParam("用户ID") @RequestParam(value = "userId", required = false) String userId,
            @ApiParam("流程定义Key") @RequestParam(value = "processDefinitionKey", required = false) String processDefinitionKey) {
        Map<String, Object> statistics = workflowTaskService.getTaskStatistics(userId, processDefinitionKey);
        return WorkflowResponseDTO.success(statistics);

    }

    @GetMapping("/history")
    @ApiOperation("获取历史任务")
    public WorkflowResponseDTO getHistoryTasks(
            @ApiParam("用户ID") @RequestParam(value = "userId", required = false) String userId,
            @ApiParam("流程实例ID") @RequestParam(value = "processInstanceId", required = false) String processInstanceId,
            @ApiParam("页码") @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @ApiParam("页大小") @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        int firstResult = WorkflowUtils.pageOffset(pageNum, pageSize);
        List<Map<String, Object>> historyTasks = workflowTaskService.getHistoryTasks(
                userId, processInstanceId, firstResult, pageSize)
                .stream().map(WorkflowUtils::historicTaskToMap).toList();
        return WorkflowResponseDTO.success(historyTasks);

    }

    @GetMapping("/{taskId}/variables")
    @ApiOperation("获取任务变量")
    public WorkflowResponseDTO getTaskVariables(
            @ApiParam("任务ID") @PathVariable String taskId) {
        Map<String, Object> variables = workflowTaskService.getTaskVariables(taskId);
        return WorkflowResponseDTO.success(variables);

    }

    @PostMapping("/{taskId}/variables")
    @ApiOperation("设置任务变量")
    public WorkflowResponseDTO setTaskVariables(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("任务变量") @RequestBody Map<String, Object> variables,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowTaskService.setTaskVariables(taskId, variables);
        return WorkflowResponseDTO.successMessage("设置任务变量成功");

    }

    @PostMapping("/{taskId}/comment")
    @ApiOperation("添加任务评论")
    public WorkflowResponseDTO addTaskComment(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("评论内容") @RequestParam String comment,
            @ApiParam("用户ID") @RequestParam String userId) {
        Task task = workflowTaskService.getTaskDetail(taskId);
        workflowTaskService.addTaskComment(taskId, task.getProcessInstanceId(), comment, userId);
        return WorkflowResponseDTO.successMessage("添加任务评论成功");

    }

    @GetMapping("/{taskId}/comments")
    @ApiOperation("获取任务评论")
    public WorkflowResponseDTO getTaskComments(
            @ApiParam("任务ID") @PathVariable String taskId) {
        List<Map<String, Object>> comments = workflowTaskService.getTaskComments(taskId);
        return WorkflowResponseDTO.success(comments);

    }

    @PostMapping("/{taskId}/dueDate")
    @ApiOperation("设置任务到期时间")
    public WorkflowResponseDTO setTaskDueDate(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("到期时间") @RequestParam Date dueDate,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowTaskService.setTaskDueDate(taskId, dueDate);
        return WorkflowResponseDTO.successMessage("设置任务到期时间成功");

    }

    @GetMapping("/candidate")
    @ApiOperation("获取候选任务")
    public WorkflowResponseDTO getCandidateTasks(
            @ApiParam("用户ID") @RequestParam String userId,
            @ApiParam("用户组列表") @RequestParam(value = "groupIds", required = false) List<String> groupIds,
            @ApiParam("页码") @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @ApiParam("页大小") @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        int firstResult = WorkflowUtils.pageOffset(pageNum, pageSize);
        List<Map<String, Object>> candidateTasks = workflowTaskService.getCandidateTaskList(
                userId, groupIds, firstResult, pageSize)
                .stream().map(WorkflowUtils::taskToMap).toList();
        return WorkflowResponseDTO.success(candidateTasks);

    }

    @PostMapping("/batch/complete")
    @ApiOperation("批量完成任务")
    public WorkflowResponseDTO batchCompleteTasks(
            @ApiParam("任务ID列表") @RequestParam List<String> taskIds,
            @ApiParam("任务变量") @RequestBody(required = false) Map<String, Object> variables,
            @ApiParam("用户ID") @RequestParam String userId,
            @ApiParam("备注") @RequestParam(value = "comment", required = false) String comment) {
        workflowTaskService.batchCompleteTask(taskIds, variables, userId, comment);
        return WorkflowResponseDTO.success("批量完成任务成功", Map.of("completedCount", taskIds.size()));

    }

    @GetMapping("/{taskId}/form")
    @ApiOperation("获取任务表单数据")
    public WorkflowResponseDTO getTaskFormData(
            @ApiParam("任务ID") @PathVariable String taskId) {
        Map<String, Object> formData = workflowTaskService.getTaskFormData(taskId);
        return WorkflowResponseDTO.success(formData);

    }

    @PostMapping("/{taskId}/form")
    @ApiOperation("保存任务表单数据")
    public WorkflowResponseDTO saveTaskFormData(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("表单数据") @RequestBody Map<String, Object> formData,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowTaskService.setTaskVariables(taskId, formData);
        return WorkflowResponseDTO.successMessage("保存任务表单数据成功");

    }

    @GetMapping("/{taskId}/approval/history")
    @ApiOperation("获取任务审批历史")
    public WorkflowResponseDTO getTaskApprovalHistory(
            @ApiParam("任务ID") @PathVariable String taskId) {
        Task task = workflowTaskService.getTaskDetail(taskId);
        List<Map<String, Object>> approvalHistory = workflowTaskService.getTaskApprovalHistory(task.getProcessInstanceId());
        return WorkflowResponseDTO.success(approvalHistory);

    }

    @PostMapping("/{taskId}/reminder")
    @ApiOperation("设置任务提醒")
    public WorkflowResponseDTO setTaskReminder(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("提醒时间") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Date reminderTime,
            @ApiParam("提醒方式") @RequestParam String reminderType,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowTaskService.setTaskReminder(taskId, reminderTime, reminderType);
        return WorkflowResponseDTO.successMessage("设置任务提醒成功");

    }

    @DeleteMapping("/{taskId}/reminder")
    @ApiOperation("取消任务提醒")
    public WorkflowResponseDTO cancelTaskReminder(
            @ApiParam("任务ID") @PathVariable String taskId,
            @ApiParam("用户ID") @RequestParam String userId) {
        workflowTaskService.cancelTaskReminder(taskId);
        return WorkflowResponseDTO.successMessage("取消任务提醒成功");

    }

}
