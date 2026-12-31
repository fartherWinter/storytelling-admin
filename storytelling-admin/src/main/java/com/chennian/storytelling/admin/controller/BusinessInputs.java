package com.chennian.storytelling.admin.controller;

import com.chennian.storytelling.admin.accounting.Reconciliation;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.*;
import static com.chennian.storytelling.admin.controller.BusinessProjection.*;
import static com.chennian.storytelling.admin.operations.MaterialAvailability.*;

@Repository
@Profile({"acceptance","business"})
@RequiredArgsConstructor
class BusinessInputs {
    private final JdbcTemplate db;
    private final Reconciliation reconciliation;
    Snapshot freeze(String date){
        Map<String,Long> stock=new HashMap<>();
        db.query("SELECT CONCAT(product_id,':',warehouse_id), available_quantity FROM erp_inventory",rs->{stock.put(rs.getString(1),rs.getLong(2));});
        var flows=db.query("""
            SELECT DATEDIFF(due_on,?), IF(kind='SALE',posted-settled,settled-posted)
            FROM erp_trade_order WHERE posted<>settled ORDER BY order_no
            """,(rs,n)->new Flow(rs.getInt(1),rs.getBigDecimal(2)),date);
        var items=db.query("""
            SELECT CONCAT(l.product_id,':',l.warehouse_id),o.order_no,o.kind,DATEDIFF(o.delivery_on,?),DATEDIFF(o.due_on,?),
            l.quantity-l.fulfilled,COALESCE((SELECT SUM(remaining) FROM erp_stock_reservation r WHERE r.line_id=l.id),0),
            l.price,COALESCE(s.valuation/NULLIF(s.quantity,0),p.purchase_price),NULL AS job_created,
            o.id,p.product_name,p.product_code,w.warehouse_name,0 AS issued,NULL AS purchase_id,NULL AS child_id
            FROM erp_trade_line l JOIN erp_trade_order o ON l.order_id=o.id AND l.revision=o.revision
            JOIN erp_warehouse w ON w.id=l.warehouse_id
            JOIN erp_product p ON p.product_id=l.product_id LEFT JOIN erp_fin_stock s ON s.product_id=l.product_id AND s.warehouse_id=l.warehouse_id
            WHERE o.state IN %s AND l.quantity>l.fulfilled
            UNION ALL SELECT CONCAT(b.product_id,':',j.warehouse_id),j.id,'MAKE',DATEDIFF(j.due,?),0,j.qty-j.passed-j.scrapped,0,0,0,j.created_at,
            j.id,p.product_name,p.product_code,w.warehouse_name,0,NULL,NULL
            FROM erp_ops_job j JOIN erp_ops_bom b ON b.id=j.bom_id JOIN erp_warehouse w ON w.id=j.warehouse_id
            JOIN erp_product p ON p.product_id=b.product_id WHERE j.state<>'CANCELLED' AND j.qty>j.passed+j.scrapped
            UNION ALL SELECT CONCAT(n.product_id,':',j.warehouse_id),j.id,'NEED',DATEDIFF(j.due,?),0,n.qty-n.issued,0,0,0,j.created_at,
            j.id,p.product_name,p.product_code,w.warehouse_name,n.issued,n.purchase_id,n.child_id
            FROM erp_ops_need n JOIN erp_ops_job j ON j.id=n.job_id JOIN erp_warehouse w ON w.id=j.warehouse_id
            JOIN erp_product p ON p.product_id=n.product_id WHERE j.state IN %s AND n.qty>n.issued
            ORDER BY 4,job_created,2,1
            """.formatted(OPEN_ORDERS,ACTIVE_JOBS),(rs,n)->new Item(rs.getString(1),rs.getString(2),rs.getString(3),
                rs.getInt(4),rs.getInt(5),rs.getLong(6),rs.getLong(7),rs.getBigDecimal(8),rs.getBigDecimal(9),
                new Source(rs.getString("id"),rs.getString("product_name"),rs.getString("product_code"),
                        rs.getString("warehouse_name"),rs.getLong("issued"),rs.getString("purchase_id"),rs.getString("child_id"))),
                date,date,date,date);
        return new Snapshot(date,reconciliation.cashBalance(),stock,flows,items);
    }
}
