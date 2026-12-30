package com.chennian.storytelling.workflow.service.impl;

import com.chennian.storytelling.workflow.exception.WorkflowException.PermissionException;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
import java.util.Objects;

@Service
@Profile({"acceptance", "business"})
@RequiredArgsConstructor
@Transactional
public class TradeApproval {
    private final JdbcTemplate db;
    private final RuntimeService runtime;
    private final TaskService tasks;
    private final RepositoryService definitions;

    public record Result(String orderId, int revision, String instanceId, String applicant,
                         String state, String reviewer, String comment) {}

    public Result submit(String id, int version, String actor, JsonNode snapshot) {
        if (!actor.equals(snapshot.path("ownerId").asText()) || !id.equals(snapshot.path("id").asText())
                || version != snapshot.path("revision").asInt() || !snapshot.path("lines").isArray())
            throw new PermissionException("仅制单人可提交当前版本");
        db.update("""
                INSERT INTO wf_trade_approval(order_id,revision,applicant_id,snapshot,state)
                VALUES (?,?,?,?,'PENDING') ON DUPLICATE KEY UPDATE order_id=order_id
                """,id,version,actor,snapshot.toString());
        var current = get(id,version);
        if (!actor.equals(current.applicant)) throw new PermissionException("单据申请人不匹配");
        if (current.instanceId != null) return current;
        if (definitions.createProcessDefinitionQuery().processDefinitionKey("tradeReview").count() == 0)
            definitions.createDeployment().name("采销单据审核").enableDuplicateFiltering()
                    .addClasspathResource("workflows/trade.bpmn20.xml").deploy();
        var instance = runtime.startProcessInstanceByKey("tradeReview",id + ":" + version,
                Map.of("applicantId",actor,"orderNo",snapshot.path("orderNo").asText()));
        db.update("UPDATE wf_trade_approval SET instance_id=? WHERE order_id=? AND revision=?",instance.getId(),id,version);
        return get(id,version);
    }

    public Result get(String id, int version) {
        var rows = db.query("SELECT * FROM wf_trade_approval WHERE order_id=? AND revision=? FOR UPDATE",
                (r,n) -> new Result(id,version,r.getString("instance_id"),r.getString("applicant_id"),
                        r.getString("state"),r.getString("reviewer_id"),r.getString("comment")),id,version);
        if (rows.isEmpty()) throw new IllegalArgumentException("未找到该版本的审批");
        return rows.getFirst();
    }

    public Result decide(String id,int version,String actor,boolean approved,String comment) {
        var current = get(id,version);
        if (actor.equals(current.applicant)) throw new PermissionException("制单人不能审核自己的单据");
        if (!approved && (comment == null || comment.isBlank())) throw new IllegalArgumentException("请填写驳回原因");
        String state = approved ? "APPROVED" : "REJECTED";
        if (!"PENDING".equals(current.state)) {
            if (actor.equals(current.reviewer) && state.equals(current.state) && Objects.equals(comment,current.comment)) return current;
            throw new IllegalArgumentException("此版本已处理，请同步审批结果");
        }
        var task = tasks.createTaskQuery().processInstanceId(current.instanceId).taskCandidateGroup("trade-reviewers").active().singleResult();
        if (task == null) throw new IllegalArgumentException("审核任务不可用");
        tasks.claim(task.getId(), actor);
        tasks.complete(task.getId(), Map.of("approved", approved));
        db.update("""
                UPDATE wf_trade_approval SET state=?,reviewer_id=?,comment=?,decided_at=CURRENT_TIMESTAMP(3)
                WHERE order_id=? AND revision=?
                """,state,actor,comment,id,version);
        return get(id,version);
    }
}
