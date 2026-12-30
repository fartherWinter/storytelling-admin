package com.chennian.storytelling.service.inventory;

import com.chennian.storytelling.bean.dto.InventoryMovement.Action;
import com.chennian.storytelling.common.exception.ServiceException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Repository
@Transactional(readOnly = true)
public class InventoryLedger {
    private final JdbcTemplate db;

    public InventoryLedger(JdbcTemplate db) { this.db = db; }

    public record Leg(long revision, String businessNo, LocalDateTime at, int action, long warehouseId,
                      String warehouseName, int before, int delta, int after, int locked, String operator, String reason) {}
    public record Replay(long productId, long revision, long latest, Map<Long, Stock> positions) {}

    public long latest(long product) {
        return db.query("SELECT inventory_revision FROM erp_product WHERE product_id=?", rs -> {
            if (!rs.next()) throw new ServiceException("商品不存在");
            return rs.getLong(1);
        }, product);
    }

    public List<Leg> timeline(long product, Long warehouse, LocalDateTime from, LocalDateTime to, long until) {
        return db.query("""
            SELECT e.revision,e.business_no,e.occurred_at,l.operation_type,l.warehouse_id,l.warehouse_name,
                   l.before_quantity,l.change_quantity,l.after_quantity,l.locked_after,l.operator_name,l.reason
            FROM erp_inventory_event e JOIN erp_inventory_log l
            ON e.business_no=l.document_number AND e.product_id=l.product_id
            WHERE e.product_id=? AND e.revision<=?
            AND (? IS NULL OR e.occurred_at>=?) AND (? IS NULL OR e.occurred_at<?)
            AND (? IS NULL OR EXISTS (SELECT 1 FROM erp_inventory_log m WHERE m.document_number=e.business_no
                  AND m.product_id=e.product_id AND m.warehouse_id=?))
            ORDER BY e.revision,l.id
            """, (rs, n) -> new Leg(rs.getLong(1), rs.getString(2), rs.getTimestamp(3).toLocalDateTime(),
                rs.getInt(4), rs.getLong(5), rs.getString(6), rs.getInt(7), rs.getInt(8), rs.getInt(9),
                rs.getInt(10), rs.getString(11), rs.getString(12)), product, until, from, from, to, to, warehouse, warehouse);
    }

    public Replay replay(long product, Long requested) {
        long latest = latest(product);
        long version = requested == null ? latest : requested;
        if (version < 0 || version > latest) throw new ServiceException("库存版本不存在");
        return new Replay(product, version, latest, rebuild(timeline(product, null, null, null, version), version));
    }

    static Map<Long, Stock> rebuild(List<Leg> legs, long version) {
        Map<Long, Stock> positions = new LinkedHashMap<>();
        long previous = 0;
        Leg outbound = null;
        for (Leg leg : legs) {
            if (outbound != null) {
                if (leg.action() != Action.TRANSFER.code || leg.revision() != outbound.revision()
                        || outbound.warehouseId() == leg.warehouseId() || leg.delta() != -outbound.delta()) {
                    throw new ServiceException("调拨出入库不平衡，请核对单据 " + outbound.businessNo());
                }
                outbound = null;
            } else if (leg.action() == Action.TRANSFER.code) {
                if (leg.delta() >= 0 || leg.revision() == previous) throw new ServiceException("调拨缺少出库流水");
                outbound = leg;
            }
            Stock current = positions.getOrDefault(leg.warehouseId(), Stock.EMPTY);
            if (leg.revision() > previous + 1 || current.quantity() != leg.before()
                    || (long) leg.before() + leg.delta() != leg.after()) {
                throw new ServiceException("库存事件不连续，请核对单据 " + leg.businessNo());
            }
            positions.put(leg.warehouseId(), new Stock(leg.after(), leg.locked()));
            previous = leg.revision();
        }
        if (outbound != null) throw new ServiceException("调拨缺少入库流水 " + outbound.businessNo());
        if (previous != version) throw new ServiceException("缺少库存事件");
        return positions;
    }
}
