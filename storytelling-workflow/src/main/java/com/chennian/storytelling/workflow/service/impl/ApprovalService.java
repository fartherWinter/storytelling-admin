package com.chennian.storytelling.workflow.service.impl;

import com.chennian.storytelling.workflow.exception.WorkflowException.PermissionException;
import com.chennian.storytelling.workflow.exception.WorkflowException.ResourceNotFoundException;
import com.chennian.storytelling.workflow.service.WorkflowFormService;
import com.chennian.storytelling.workflow.service.WorkflowService;
import com.chennian.storytelling.workflow.service.WorkflowTaskService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.HistoryService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.TaskService;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

@Service
@Transactional
@RequiredArgsConstructor
public class ApprovalService {
    private static final String PROCESS = "twoLevelApproval";
    private static final String TEMPLATE = "twoLevelForm";
    private static final String ID = "[1-9][0-9]{0,18}";
    private final WorkflowService workflow;
    private final WorkflowTaskService assignment;
    private final TaskService tasks;
    private final HistoryService history;
    private final RepositoryService repository;
    private final WorkflowDocuments documents;
    private final WorkflowFormService forms;
    private final JdbcTemplate jdbc;

    public record Submission(@NotBlank @Size(max = 120) String title, @NotBlank @Size(max = 2000) String reason,
                             @Pattern(regexp = ID) String firstApproverId, @Pattern(regexp = ID) String secondApproverId) {
        Map<String, Object> fields() {
            return Map.of("title", title.strip(), "reason", reason.strip());
        }
    }
    public record Decision(@NotNull Boolean approved, @Size(max = 1000) String comment) {}
    public record Assignment(@NotBlank @Pattern(regexp = ID) String targetId, @Size(max = 1000) String comment) {}
    public record Action(String taskId, String actorId, String action, String targetId, String comment, Timestamp time) {}
    public record Approval(String instanceId, String formId, String applicantId, Timestamp createdAt, String status,
                           String taskId, String assignee, boolean delegated, boolean suspended,
                           Map<String, Object> form, List<Map<String, Object>> revisions, List<Action> history) {}

    public Map<String, Object> deploy(String actor) {
        var deployment = repository.createDeployment().name("两级审批").enableDuplicateFiltering()
                .addClasspathResource("workflows/two-level.bpmn20.xml").deploy();
        if (forms.getFormTemplate(TEMPLATE) == null) {
            documents.put("template", TEMPLATE, null, Map.of("id", TEMPLATE, "name", "审批申请", "createUserId", actor,
                    "fields", List.of(Map.of("name", "title", "required", true), Map.of("name", "reason", "required", true))));
            documents.put("definition", PROCESS, PROCESS, Map.of("id", PROCESS, "templateId", TEMPLATE,
                    "processDefinitionKey", PROCESS, "formType", "start"));
        }
        return Map.of("deploymentId", deployment.getId(), "processDefinitionKey", PROCESS, "templateId", TEMPLATE);
    }

    public Approval start(Submission input, String actor) {
        if (workflow.getLatestProcessDefinitionByKey(PROCESS) == null) throw new IllegalArgumentException("请先部署两级审批流程");
        String formId = forms.saveFormData(TEMPLATE, input.fields(), actor);
        String id = workflow.startProcess(PROCESS, formId, Map.of(
                "applicantId", actor, "firstApproverId", input.firstApproverId == null ? actor : input.firstApproverId,
                "secondApproverId", input.secondApproverId == null ? actor : input.secondApproverId,
                "formId", formId), actor).getId();
        jdbc.update("insert into wf_approval(instance_id,form_id,applicant_id) values (?,?,?)", id, formId, actor);
        log(id, null, actor, "START", null, null);
        return get(id, actor, false);
    }

    public boolean deployed() {
        return workflow.getLatestProcessDefinitionByKey(PROCESS) != null && forms.getFormTemplate(TEMPLATE) != null;
    }

    public List<Approval> list(String actor, boolean admin) {
        List<String> ids = jdbc.queryForList("""
                select a.instance_id from wf_approval a where ?=1 or a.applicant_id=?
                or exists (select 1 from ACT_RU_TASK t where t.PROC_INST_ID_=a.instance_id and t.ASSIGNEE_=?)
                or exists (select 1 from wf_approval_action h where h.instance_id=a.instance_id and h.actor_id=?)
                order by a.created_at desc, a.instance_id desc limit 100
                """, String.class, admin ? 1 : 0, actor, actor, actor);
        return ids.stream().map(id -> read(id, actor, admin, false)).toList();
    }

    public Approval get(String id, String actor, boolean admin) {
        return read(id, actor, admin, true);
    }

    private Approval read(String id, String actor, boolean admin, boolean detail) {
        var rows = jdbc.queryForList("select applicant_id,form_id,created_at from wf_approval where instance_id=?", id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("申请不存在");
        var row = rows.get(0);
        String applicant = (String) row.get("applicant_id");
        String formId = (String) row.get("form_id");
        Task task = tasks.createTaskQuery().processInstanceId(id).singleResult();
        if (!admin && !actor.equals(applicant) && (task == null || !actor.equals(task.getAssignee()))
                && jdbc.queryForObject("select count(*) from wf_approval_action where instance_id=? and actor_id=?",
                Long.class, id, actor) == 0) throw new PermissionException("只能查看自己参与的审批");
        String status;
        if (task == null) {
            var process = history.createHistoricProcessInstanceQuery().processInstanceId(id).finished().singleResult();
            status = process != null && "approvedEnd".equals(process.getEndActivityId()) ? "APPROVED" : "TERMINATED";
        } else {
            status = switch (task.getTaskDefinitionKey()) {
                case "review" -> "REVIEW";
                case "confirm" -> "CONFIRM";
                case "revise" -> "REJECTED";
                default -> throw new IllegalStateException("未知审批节点");
            };
        }
        List<Action> actions = detail ? jdbc.query("""
                select task_id,actor_id,action_type,target_id,note,recorded_at from wf_approval_action
                where instance_id=? order by action_id
                """, (rs, n) -> new Action(rs.getString(1), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getTimestamp(6)), id) : List.of();
        return new Approval(id, formId, applicant, (Timestamp) row.get("created_at"), status,
                task == null ? null : task.getId(), task == null ? null : task.getAssignee(),
                task != null && task.getDelegationState() == DelegationState.PENDING, task != null && task.isSuspended(),
                forms.getFormData(formId), detail ? forms.getFormDataHistory(formId) : List.of(), actions);
    }

    public Approval decide(String taskId, String actor, Decision input) {
        Task task = assigned(taskId, actor);
        if ("revise".equals(task.getTaskDefinitionKey())) throw new IllegalArgumentException("请由申请人修改后重新提交");
        if (!input.approved && (input.comment == null || input.comment.isBlank())) throw new IllegalArgumentException("请填写驳回原因");
        String id = task.getProcessInstanceId();
        if (task.getDelegationState() == DelegationState.PENDING) {
            tasks.resolveTask(taskId);
            log(id, taskId, actor, input.approved ? "RECOMMEND_APPROVE" : "RECOMMEND_REJECT", task.getOwner(), input.comment);
        } else {
            workflow.approveTask(taskId, input.approved, input.comment, null, actor);
            log(id, taskId, actor, input.approved ? "APPROVE" : "REJECT", null, input.comment);
        }
        return get(id, actor, false);
    }

    public Approval resubmit(String taskId, String actor, Submission input) {
        Task task = assigned(taskId, actor);
        String id = task.getProcessInstanceId();
        Approval approval = get(id, actor, false);
        if (!"revise".equals(task.getTaskDefinitionKey()) || !actor.equals(approval.applicantId))
            throw new PermissionException("仅申请人可在驳回后修改");
        forms.updateFormData(approval.formId, input.fields(), actor);
        workflow.completeTask(taskId, Map.of(), actor);
        log(id, taskId, actor, "RESUBMIT", null, null);
        return get(id, actor, false);
    }

    public Approval assign(String taskId, String actor, Assignment input, boolean delegate) {
        Task task = assigned(taskId, actor);
        if (actor.equals(input.targetId) || task.getDelegationState() == DelegationState.PENDING
                || "revise".equals(task.getTaskDefinitionKey())) throw new IllegalArgumentException("当前任务不能指派给该用户");
        if (delegate) assignment.delegateTask(taskId, input.targetId, actor, input.comment);
        else assignment.transferTask(taskId, input.targetId, actor, input.comment);
        log(task.getProcessInstanceId(), taskId, actor, delegate ? "DELEGATE" : "TRANSFER", input.targetId, input.comment);
        return get(task.getProcessInstanceId(), actor, false);
    }

    public Approval suspend(String id, String actor, boolean suspend) {
        Approval approval = get(id, actor, true);
        if (approval.taskId == null || approval.suspended == suspend) throw new IllegalArgumentException("当前状态不允许此操作");
        if (suspend) workflow.suspendProcessInstance(id);
        else workflow.activateProcessInstance(id);
        log(id, approval.taskId, actor, suspend ? "SUSPEND" : "RESUME", null, null);
        return get(id, actor, true);
    }

    private Task assigned(String taskId, String actor) {
        var task = tasks.createTaskQuery().taskId(taskId).processDefinitionKey(PROCESS).singleResult();
        if (task == null) throw new ResourceNotFoundException("任务不存在或已处理");
        if (!actor.equals(task.getAssignee())) throw new PermissionException("仅当前处理人可操作任务");
        if (task.isSuspended()) throw new IllegalArgumentException("申请已挂起");
        return task;
    }

    private void log(String id, String taskId, String actor, String action, String target, String note) {
        jdbc.update("""
                insert into wf_approval_action(instance_id,task_id,actor_id,action_type,target_id,note)
                values (?,?,?,?,?,?)
                """, id, taskId, actor, action, target, note);
    }
}
