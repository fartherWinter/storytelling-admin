package com.chennian.storytelling.workflow.service.impl;

import com.chennian.storytelling.workflow.exception.WorkflowException.PermissionException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Profile({"acceptance", "business"})
@RequiredArgsConstructor
@Transactional
public class TransferApproval {
    private final JdbcTemplate db;
    private final RuntimeService runtime;
    private final TaskService tasks;
    private final RepositoryService definitions;
    private final ObjectMapper json;

    public record Entry(String id, String instanceId, String applicant, JsonNode plan,
                        String state, String reviewer, String comment) {}

    public Entry submit(String id, String actor, JsonNode plan) {
        if (!actor.equals(plan.path("ownerId").asText()) || !id.equals(plan.path("id").asText())
                || !"SUBMITTED".equals(plan.path("state").asText())) throw new PermissionException("只能提交本人已冻结的方案");
        // A concurrent retry waits for the winner's transaction, including creation of the engine instance.
        db.update("""
                INSERT INTO wf_transfer_approval(plan_id,instance_id,applicant_id,snapshot,state)
                VALUES (?,?,?,?,'PENDING') ON DUPLICATE KEY UPDATE plan_id=plan_id
                """, id, id, actor, plan.toString());
        var existing = get(id, true);
        if (!existing.applicant.equals(actor)) throw new PermissionException("调拨方案不属于当前申请人");
        if (!id.equals(existing.instanceId)) return existing;
        if (definitions.createProcessDefinitionQuery().processDefinitionKey("inventoryTransfer").count() == 0) {
            definitions.createDeployment().name("库存调拨复核").enableDuplicateFiltering()
                    .addClasspathResource("workflows/transfer.bpmn20.xml").deploy();
        }
        String instance = runtime.startProcessInstanceByKey("inventoryTransfer", id, Map.of("applicantId", actor)).getId();
        db.update("UPDATE wf_transfer_approval SET instance_id=? WHERE plan_id=?", instance, id);
        return get(id, true);
    }

    public List<Entry> inbox(String actor) {
        return db.query("""
                SELECT * FROM wf_transfer_approval WHERE (state='PENDING' AND applicant_id<>?) OR reviewer_id=?
                ORDER BY state='PENDING' DESC, created_at DESC LIMIT 100
                """, this::entry, actor, actor);
    }

    public List<Entry> mine(String actor) {
        return db.query("SELECT * FROM wf_transfer_approval WHERE applicant_id=? ORDER BY created_at DESC LIMIT 100",
                this::entry, actor);
    }

    @Transactional(readOnly = true)
    public Map<String,Object> queue(String actor, String scope, String keyword, int current, int size) {
        if (current < 1 || size < 1 || size > 100 || keyword.length() > 100) throw new IllegalArgumentException("查询参数不正确");
        var condition = switch (scope) {
            case "mine" -> "applicant_id=?";
            case "pending" -> "state='PENDING' AND applicant_id<>?";
            case "reviewed" -> "reviewer_id=?";
            default -> throw new IllegalArgumentException("未知队列");
        };
        String where = " FROM wf_transfer_approval WHERE " + condition +
                " AND (LOCATE(?,snapshot)>0 OR LOCATE(?,comment)>0)";
        var term = keyword.strip();
        long total = db.queryForObject("SELECT COUNT(*)" + where, Long.class, actor, term, term);
        var rows = db.query("SELECT *" + where + " ORDER BY created_at DESC,plan_id DESC LIMIT ? OFFSET ?",
                this::entry,actor,term,term,size,(long)(current-1)*size);
        return Map.of("records",rows,"total",total);
    }

    public record State(String id, String state, String comment) {}

    @Transactional(readOnly = true)
    public List<State> states(String actor, List<UUID> ids) {
        if (ids.isEmpty() || ids.size()>100) throw new IllegalArgumentException("每次最多查询 100 条申请");
        var args = new ArrayList<String>();
        args.add(actor);
        ids.forEach(id -> args.add(id.toString()));
        var placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        return db.query("SELECT plan_id,state,comment FROM wf_transfer_approval WHERE applicant_id=? AND plan_id IN (" +
                placeholders + ")", (rs,i)->new State(rs.getString(1),rs.getString(2),rs.getString(3)),args.toArray());
    }

    public Entry status(String id, String actor) {
        var entry = get(id, false);
        if (!actor.equals(entry.applicant)) throw new PermissionException("仅申请人可查询审批结果");
        return entry;
    }

    public Entry decide(String id, String reviewer, boolean approved, String comment) {
        var item = get(id, true);
        if (reviewer.equals(item.applicant)) throw new PermissionException("不能审核本人的调拨方案");
        if (!"PENDING".equals(item.state)) throw new IllegalArgumentException("该方案已审核");
        if (!approved && (comment == null || comment.isBlank())) throw new IllegalArgumentException("请填写驳回原因");
        var task = tasks.createTaskQuery().processInstanceId(item.instanceId).taskCandidateGroup("transfer-reviewers")
                .active().singleResult();
        if (task == null) throw new IllegalArgumentException("审批任务不可用");
        tasks.claim(task.getId(), reviewer);
        tasks.complete(task.getId(), Map.of("approved", approved));
        db.update("""
            UPDATE wf_transfer_approval SET state=?, reviewer_id=?, comment=?, decided_at=CURRENT_TIMESTAMP
            WHERE plan_id=?
            """, approved ? "APPROVED" : "REJECTED", reviewer, comment, id);
        return get(id, true);
    }

    private Entry get(String id, boolean lock) {
        var items = db.query("SELECT * FROM wf_transfer_approval WHERE plan_id=?" + (lock ? " FOR UPDATE" : ""), this::entry, id);
        if (items.isEmpty()) throw new IllegalArgumentException("调拨审批不存在");
        return items.getFirst();
    }

    private Entry entry(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        try {
            return new Entry(rs.getString("plan_id"), rs.getString("instance_id"), rs.getString("applicant_id"),
                    json.readTree(rs.getString("snapshot")), rs.getString("state"), rs.getString("reviewer_id"),
                    rs.getString("comment"));
        } catch (JsonProcessingException e) { throw new IllegalStateException("审批快照不可读", e); }
    }
}
