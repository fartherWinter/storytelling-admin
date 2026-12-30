package com.chennian.storytelling.report.service;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static com.chennian.storytelling.common.constant.InventoryEvents.QUEUE;

@Service
@Profile({"acceptance", "business"})
@RequiredArgsConstructor
public class InventoryProjection {
    private final JdbcTemplate db;

    @RabbitListener(queuesToDeclare = @Queue(value=QUEUE, durable="true"))
    @Transactional
    public void project(String message) {
        db.update("""
            INSERT INTO report_inventory_fact(product_id,revision,warehouse_id,quantity,delta,occurred_at)
            SELECT e.product_id,e.revision,l.warehouse_id,l.after_quantity,l.change_quantity,e.occurred_at
            FROM domain_event_outbox o JOIN erp_inventory_event e ON e.product_id=o.product_id AND e.revision=o.revision
            JOIN erp_inventory_log l ON e.business_no=l.document_number AND e.product_id=l.product_id
            WHERE o.id=? ON DUPLICATE KEY UPDATE quantity=l.after_quantity,delta=l.change_quantity
            """, Long.parseLong(message));
    }

    public long pending() {
        return db.queryForObject("""
            SELECT COUNT(*) FROM erp_inventory_event e
            WHERE e.occurred_at >= CURRENT_DATE - INTERVAL 29 DAY
              AND EXISTS (SELECT 1 FROM erp_inventory_log l
                WHERE l.product_id=e.product_id AND l.document_number=e.business_no
                AND NOT EXISTS (SELECT 1 FROM report_inventory_fact f WHERE f.product_id=e.product_id
                  AND f.revision=e.revision AND f.warehouse_id=l.warehouse_id))
            """, Long.class);
    }

    public List<Map<String,Object>> activity() {
        return db.queryForList("""
            SELECT DATE(f.occurred_at) AS day, w.warehouse_name AS warehouse,
                   SUM(GREATEST(f.delta,0)) AS incoming, SUM(GREATEST(-f.delta,0)) AS outgoing,
                   SUM(f.delta) AS net, COUNT(*) AS movements
            FROM report_inventory_fact f JOIN erp_warehouse w ON w.id=f.warehouse_id
            WHERE f.occurred_at>=CURRENT_DATE - INTERVAL 29 DAY
            GROUP BY DATE(f.occurred_at), w.id,w.warehouse_name ORDER BY day DESC,w.id
            """);
    }
}
