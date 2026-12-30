package com.chennian.storytelling.admin.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile({"acceptance", "business"})
@RequestMapping("/erp/workbench")
@RequiredArgsConstructor
public class WorkbenchController {
    private final JdbcTemplate db;

    @GetMapping("/positions")
    @SaCheckPermission("erp:inventory:list")
    public ServerResponseEntity<?> positions(@RequestParam long productId) {
        return ServerResponseEntity.success(db.queryForList("""
                SELECT w.id,w.warehouse_name name,COALESCE(i.available_quantity,0) available,
                       COALESCE(i.quantity,0) quantity,COALESCE(i.locked_quantity,0) locked
                  FROM erp_warehouse w LEFT JOIN erp_inventory i ON i.warehouse_id=w.id AND i.product_id=?
                 WHERE w.status=1 ORDER BY w.warehouse_name,w.id
                """,productId));
    }

    @GetMapping("/activity")
    @SaCheckPermission({"erp:purchase:list","erp:sales:list","erp:settlement:list"})
    public ServerResponseEntity<?> activity() {
        return ServerResponseEntity.success(db.queryForList("""
                WITH RECURSIVE days(d) AS (
                  SELECT DATE_SUB(CURRENT_DATE,INTERVAL 6 DAY) UNION ALL
                  SELECT DATE_ADD(d,INTERVAL 1 DAY) FROM days WHERE d<CURRENT_DATE
                ), amounts AS (
                  SELECT DATE(e.created_at) d,o.kind, SUM(IF(e.event_type='RETURN',-e.amount,e.amount)) value_net
                    FROM erp_trade_entry e JOIN erp_trade_order o ON o.id=e.order_id
                   WHERE e.event_type IN ('FULFILL','RETURN') AND e.created_at>=DATE_SUB(CURRENT_DATE,INTERVAL 6 DAY)
                   GROUP BY DATE(e.created_at),o.kind
                )
                SELECT CAST(days.d AS CHAR) dayLabel,
                       COALESCE(SUM(IF(kind='PURCHASE',value_net,0)),0) purchases,
                       COALESCE(SUM(IF(kind='SALE',value_net,0)),0) sales
                  FROM days LEFT JOIN amounts a ON a.d=days.d GROUP BY days.d ORDER BY days.d DESC
                """));
    }
}
