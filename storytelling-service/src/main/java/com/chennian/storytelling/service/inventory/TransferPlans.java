package com.chennian.storytelling.service.inventory;

import com.chennian.storytelling.bean.dto.InventoryMovement;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.dao.InventoryMapper;
import com.chennian.storytelling.service.InventoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TransferPlans {
    private final JdbcTemplate db;
    private final InventoryMapper stocks;
    private final InventoryService inventory;
    private final Scenarios simulations;
    private final Replenishment replenishment;

    public record Draft(String businessNo, long productId, Long revision, long warehouseId, long targetWarehouseId,
                        int quantity, String reason, String branchId) {}
    public record Plan(String id, long ownerId, String state, String productName, String source, String target,
                       LocalDateTime createdAt, Draft request, Replenishment.Evidence evidence) {}

    private static final String FROM = """
          FROM erp_transfer_plan t LEFT JOIN erp_product p ON p.product_id=t.product_id
          LEFT JOIN erp_warehouse a ON a.id=t.source_id LEFT JOIN erp_warehouse b ON b.id=t.target_id
          WHERE t.owner_id=?
          """;
    private static final String SELECT = """
          SELECT t.*,p.product_name,a.warehouse_name AS source_name,b.warehouse_name AS target_name
          """ + FROM;

    @Transactional
    public Plan create(long actor, Draft draft) {
        if (draft.businessNo == null || !draft.businessNo.matches("[A-Za-z0-9._:-]{1,80}") || draft.quantity <= 0
                || draft.warehouseId == draft.targetWarehouseId || draft.reason == null || draft.reason.isBlank()
                || draft.reason.length() > 200 || draft.revision == null) throw new ServiceException("请核对调拨信息并填写原因");
        var previous = db.query(SELECT + " AND t.business_no=?", this::map, actor, draft.businessNo);
        if (!previous.isEmpty()) {
            if (!previous.getFirst().request.equals(draft)) throw new ServiceException("业务编号已被使用");
            return previous.getFirst();
        }
        String runKey = draft.branchId == null ? null : simulations.checkBranch(actor, draft.branchId, draft.productId, draft.revision,
                draft.warehouseId, draft.targetWarehouseId, draft.quantity);
        if (db.queryForObject("SELECT COUNT(*) FROM erp_product WHERE product_id=? AND status=1", Integer.class, draft.productId) != 1
                || stocks.activeWarehouse(draft.warehouseId) == null || stocks.activeWarehouse(draft.targetWarehouseId) == null) {
            throw new ServiceException("商品或仓库不存在、已停用");
        }
        if (stocks.lockedRevision(draft.productId) != draft.revision.longValue()) throw new ServiceException("库存已变化，请重新推演");
        if (runKey!=null) {
            var selected = db.query(SELECT + " AND t.run_key=? AND t.product_id=? FOR UPDATE",this::map,actor,runKey,draft.productId);
            if (!selected.isEmpty()) {
                if (selected.getFirst().request.equals(draft)) return selected.getFirst();
                throw new ServiceException("该批次的商品已有调拨申请，请到调拨申请中查看");
            }
        }
        var position = stocks.lockStock(draft.productId, draft.warehouseId);
        if (position == null || position.getAvailableQuantity() < draft.quantity) throw new ServiceException("当前可用库存不足");
        String id = UUID.randomUUID().toString();
        db.update("""
              INSERT INTO erp_transfer_plan(id,owner_id,product_id,revision,source_id,target_id,quantity,reason,business_no,branch_id,run_key,state)
              VALUES(?,?,?,?,?,?,?,?,?,?,?,'DRAFT')
              """, id, actor, draft.productId, draft.revision, draft.warehouseId, draft.targetWarehouseId, draft.quantity,
                draft.reason, draft.businessNo, draft.branchId, runKey);
        return get(actor, id);
    }

    public List<Plan> mine(long actor) {
        return db.query(SELECT + " ORDER BY t.created_at DESC LIMIT 100", this::map, actor);
    }

    public record Review(String id, String state, String comment) {}
    public record Row(Plan plan, String state, String comment) {}
    public record Page(List<Row> records, long total) {}

    public List<String> awaiting(long actor, String after) {
        return db.queryForList("""
                SELECT id FROM erp_transfer_plan WHERE owner_id=? AND state='SUBMITTED'
                  AND (review_state IS NULL OR review_state='PENDING') AND id>? ORDER BY id LIMIT 100
                """, String.class, actor, after);
    }

    // This projection is only for queue filtering. Execution still reads Workflow's frozen approval.
    @Transactional
    public void updateReviews(long actor, List<Review> batch) {
        for (Review review : batch) {
            db.update("""
                    UPDATE erp_transfer_plan SET review_state=?,review_comment=?
                    WHERE owner_id=? AND id=? AND state='SUBMITTED'
                      AND (review_state IS NULL OR review_state='PENDING')
                    """,review.state,review.comment,actor,review.id);
        }
    }

    @Transactional(readOnly=true)
    public Page page(long actor, String state, String keyword, int current, int size) {
        String status = "IF(t.state='SUBMITTED',COALESCE(t.review_state,t.state),t.state)";
        var where = " AND (?='ALL' OR " + status + "=?) AND (LOCATE(?,p.product_name)>0 OR LOCATE(?,t.business_no)>0 OR t.id=?)";
        var query = SELECT + where;
        long total = db.queryForObject("SELECT COUNT(*) " + FROM + where,
                Long.class,actor,state,state,keyword,keyword,keyword);
        var rows = db.query(query+" ORDER BY t.created_at DESC,t.id DESC LIMIT ? OFFSET ?", (rs,i)->{
            var plan = map(rs,i);
            var review = rs.getString("review_state");
            return new Row(plan, "SUBMITTED".equals(plan.state) && review!=null ? review : plan.state, rs.getString("review_comment"));
        },actor,state,state,keyword,keyword,keyword,size,(long)(current-1)*size);
        return new Page(rows,total);
    }

    public Plan get(long actor, String id) {
        var rows = db.query(SELECT + " AND t.id=?", this::map, actor, id);
        if (rows.isEmpty()) throw new ServiceException("调拨申请不存在");
        var plan = rows.getFirst();
        if (plan.request.branchId == null) return plan;
        return new Plan(plan.id,plan.ownerId,plan.state,plan.productName,plan.source,plan.target,plan.createdAt,plan.request,
                replenishment.evidence(actor,plan.request.branchId));
    }

    private Plan map(ResultSet rs, int n) throws SQLException {
        var request = new Draft(rs.getString("business_no"), rs.getLong("product_id"), rs.getLong("revision"),
                rs.getLong("source_id"), rs.getLong("target_id"), rs.getInt("quantity"), rs.getString("reason"),
                rs.getString("branch_id"));
        return new Plan(rs.getString("id"), rs.getLong("owner_id"), rs.getString("state"), rs.getString("product_name"),
                rs.getString("source_name"), rs.getString("target_name"), rs.getTimestamp("created_at").toLocalDateTime(), request, null);
    }

    @Transactional
    public Plan freeze(long actor, String id) {
        db.update("UPDATE erp_transfer_plan SET state='SUBMITTED' WHERE owner_id=? AND id=? AND state='DRAFT'", actor, id);
        var plan = get(actor, id);
        if (!"SUBMITTED".equals(plan.state)) throw new ServiceException("该方案已结束");
        return plan;
    }

    @Transactional
    public Plan execute(Plan approved, String operator) {
        long actor = approved.ownerId;
        String id = approved.id;
        String state = db.queryForObject("SELECT state FROM erp_transfer_plan WHERE id=? AND owner_id=? FOR UPDATE",
                String.class, id, actor);
        var current = get(actor, id);
        if ("EXECUTED".equals(state)) return current;
        if (!"SUBMITTED".equals(state) || !Objects.equals(approved.request, current.request)) {
            throw new ServiceException("审批内容与当前方案不匹配");
        }
        Draft d = current.request;
        if (stocks.lockedRevision(d.productId) != d.revision.longValue()) {
            db.update("UPDATE erp_transfer_plan SET state='STALE' WHERE id=?", id);
            return get(actor, id);
        }
        db.update("UPDATE erp_transfer_plan SET state='EXECUTING' WHERE id=?", id);
        var line = new InventoryMovement(d.businessNo, d.productId, d.warehouseId, d.targetWarehouseId, d.quantity, d.reason, null);
        inventory.post(InventoryMovement.Action.TRANSFER, List.of(line), actor, operator);
        db.update("UPDATE erp_transfer_plan SET state='EXECUTED',executed_at=CURRENT_TIMESTAMP(3) WHERE id=?", id);
        return get(actor, id);
    }
}
