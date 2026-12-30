package com.chennian.storytelling.service.mall;

import com.chennian.storytelling.common.exception.ServiceException;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static com.chennian.storytelling.service.mall.MallOperationsService.check;
import static com.chennian.storytelling.service.mall.MallOperationsService.text;

/** Every write first locks the order, then its case, then (only when needed) the mall SKU. */
@Service
@Profile("mall-core")
public class MallFulfillmentService {
    private final JdbcTemplate db;
    private final MallCoreService store;
    public MallFulfillmentService(JdbcTemplate db, MallCoreService store) {
        this.db = db;
        this.store = store;
    }

    public enum Kind { RETURN, REFUND, EXCHANGE }
    public enum Action { APPROVE, REJECT, RECEIVE, REPLACE, REFUND }
    public record Request(Kind kind, String reason, BigDecimal amount) {}
    public record Evidence(String memo, String carrier, String trackingNo, String refundRef) {}
    private record Order(int status, BigDecimal paid, long sku, int quantity) {}
    private record Ticket(long id, Kind kind, String state) {}

    private Order lock(long id) {
        var records = db.query("""
                SELECT o.status,o.pay_amount,s.product_sku_id,s.product_quantity
                FROM mall_order o JOIN mall_sub_order s ON s.order_id=o.id WHERE o.id=? FOR UPDATE
                """, (r,i) -> new Order(r.getInt(1),r.getBigDecimal(2),r.getLong(3),r.getInt(4)), id);
        check(records.size() == 1, "找不到可处理的单品订单");
        return records.getFirst();
    }

    private void record(long order, Long ticket, String action, long actor, Evidence data) {
        boolean shipping = "SHIP".equals(action) || "REPLACE".equals(action);
        String memo = data.memo == null || data.memo.isBlank() ? null : text(data.memo,500);
        if ("REJECT".equals(action) || "RECEIVE".equals(action)) check(memo != null, "请填写处理说明");
        db.update("""
            INSERT INTO mall_order_event(order_id,case_id,action,actor_id,memo,carrier,tracking_no,refund_ref)
            VALUES(?,?,?,?,?,?,?,?)
            """, order, ticket, action, actor, memo,
                shipping ? text(data.carrier,64) : null, shipping ? text(data.trackingNo,100) : null,
                "REFUND".equals(action) ? text(data.refundRef,100) : null);
    }

    @Transactional
    public void ship(long id, Evidence data, long actor) {
        check(lock(id).status == 1, "仅待发货订单可登记运单");
        store.transition(id, null, MallCoreService.Step.SHIP);
        record(id, null, "SHIP", actor, data);
    }

    @Transactional
    public long open(long id, Request request, long actor) {
        Order order = lock(id);
        check(request.kind != null && order.status >= 1 && order.status <= 3 && order.paid != null,
                "请确认售后类型且订单已付款");
        check(order.status != 1 || request.kind == Kind.REFUND, "未发货订单只能申请整单退款");
        check(db.queryForList("SELECT id FROM mall_aftercare WHERE reserved_order_id=? FOR UPDATE", Long.class,id)
                .isEmpty(), "订单已有在途或已完成的售后");
        BigDecimal amount = request.kind == Kind.EXCHANGE ? BigDecimal.ZERO : request.amount;
        if (request.kind != Kind.EXCHANGE) {
            check(amount != null && amount.signum() > 0 && amount.stripTrailingZeros().scale() <= 2
                    && amount.compareTo(order.paid) <= 0, "退款金额须为正数且不超过实付金额，最多两位小数");
            check(order.status != 1 || amount.compareTo(order.paid) == 0, "未发货须退回全部实付金额");
        }
        String reason = text(request.reason,500);
        db.update("INSERT INTO mall_aftercare(order_id,kind,amount,reason,created_by) VALUES(?,?,?,?,?)",
                id, request.kind.name(), amount, reason, actor);
        Long ticket = db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        record(id, ticket, "OPEN", actor, new Evidence(reason,null,null,null));
        return ticket;
    }

    @Transactional
    public void advance(long id, Action action, Evidence data, long actor) {
        var ids = db.queryForList("SELECT order_id FROM mall_aftercare WHERE id=?", Long.class, id);
        check(!ids.isEmpty(), "未找到售后单");
        long orderId = ids.getFirst();
        Order order = lock(orderId);
        Ticket ticket = db.queryForObject("SELECT id,kind,state FROM mall_aftercare WHERE id=? FOR UPDATE",
                (r,i) -> new Ticket(r.getLong(1),Kind.valueOf(r.getString(2)),r.getString(3)), id);
        String next = switch (ticket.state) {
            case "PENDING" -> switch (action) {
                case APPROVE -> ticket.kind == Kind.REFUND ? "REFUNDING" : "RECEIVING";
                case REJECT -> "REJECTED";
                default -> null;
            };
            case "RECEIVING" -> action == Action.RECEIVE ?
                    (ticket.kind == Kind.EXCHANGE ? "REPLACING" : "REFUNDING") : null;
            case "REPLACING" -> action == Action.REPLACE ? "REPLACED" : null;
            case "REFUNDING" -> action == Action.REFUND ? "REFUNDED" : null;
            default -> null;
        };
        if (next == null) throw new ServiceException("售后进度已变化，请刷新后核对");
        record(orderId, ticket.id, action.name(), actor, data);
        if (action == Action.RECEIVE || action == Action.REFUND && order.status == 1) {
            // A received lot or an unshipped reservation goes back into the storefront exactly once.
            store.changeStock(List.of(new MallCoreService.StockChange(order.sku,order.quantity,"in")));
        } else if (action == Action.REPLACE) {
            check(store.sku(order.sku).getStatus() == 1, "补发 SKU 已停用");
            store.changeStock(List.of(new MallCoreService.StockChange(order.sku,order.quantity,"out")));
        }
        db.update("UPDATE mall_aftercare SET state=? WHERE id=?", next, id);
    }
}
