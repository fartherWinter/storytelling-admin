package com.chennian.storytelling.admin.trade;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.chennian.storytelling.admin.trade.TradeOrders.*;

@Service
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@Transactional(readOnly=true)
public class TradeQueries {
    private final JdbcTemplate db;
    private final TradeOrders orders;

    public Map<String,Object> summary(long actor,Set<String> grants) {
        var result=new LinkedHashMap<String,Object>();
        for (var k:Kind.values()) {
            var name=k==Kind.PURCHASE?"purchase":"sales";
            if (!grants.contains("erp:"+name+":list")) continue;
            if (grants.contains("erp:trade:review")) result.put(name+"Review",db.queryForObject(
                    "SELECT COUNT(*) FROM erp_trade_order WHERE kind=? AND state='PENDING' AND owner_id<>?",Long.class,k.name(),actor));
            result.put(name+"Open",db.queryForObject(
                    "SELECT COUNT(*) FROM erp_trade_order WHERE kind=? AND state IN ('APPROVED','PARTIAL')",Long.class,k.name()));
            if (k==Kind.PURCHASE) result.put("requests",db.queryForObject(
                    "SELECT COUNT(*) FROM erp_purchase_request WHERE order_id IS NULL AND rfq_id IS NULL", Long.class));
        }
        if (grants.contains("erp:settlement:list")) result.putAll(db.queryForMap("""
                SELECT COALESCE(SUM(IF(kind='SALE',GREATEST(posted-settled,0),GREATEST(settled-posted,0))),0) receivable,
                       COALESCE(SUM(IF(kind='PURCHASE',GREATEST(posted-settled,0),GREATEST(settled-posted,0))),0) payable,
                       COUNT(IF(due_on<CURRENT_DATE AND posted<>settled,1,NULL)) overdue
                FROM erp_trade_order
                """));
        return result;
    }

    public List<Map<String,Object>> schedule(long productId) {
        return db.queryForList("""
                SELECT o.id,o.order_no orderNo,o.kind,CAST(o.delivery_on AS CHAR) deliveryOn,l.product_id productId,
                l.warehouse_id warehouseId,l.quantity-l.fulfilled-COALESCE((SELECT SUM(r.remaining) FROM erp_stock_reservation r WHERE r.line_id=l.id),0) remaining
                FROM erp_trade_order o JOIN erp_trade_line l ON l.order_id=o.id AND l.revision=o.revision
                WHERE o.state IN ('APPROVED','PARTIAL') AND l.product_id=? AND l.fulfilled<l.quantity
                AND o.delivery_on>=CURRENT_DATE AND o.delivery_on<DATE_ADD(CURRENT_DATE,INTERVAL 7 DAY)
                ORDER BY o.delivery_on,o.order_no
                """,productId);
    }

    public Map<String,Object> options(Kind kind,String keyword,Long productId,Long partnerId,boolean edit) {
        var output=new HashMap<String,Object>();
        String search="%"+text(keyword,100)+"%";
        output.put("products",db.queryForList("""
                SELECT product_id id,product_code code,product_name name,unit,purchase_price purchasePrice,sale_price salePrice
                FROM erp_product WHERE status=1 AND (product_code LIKE ? OR product_name LIKE ? OR product_id=?)
                ORDER BY product_id=? DESC,product_id DESC LIMIT 80
                """,search,search,productId,productId));
        output.put("warehouses",db.queryForList("SELECT id,warehouse_name name FROM erp_warehouse WHERE status=1 ORDER BY id"));
        if (edit) {
            String sql=kind==Kind.PURCHASE ?
                    "SELECT supplier_id id,supplier_name name,supplier_code code FROM erp_supplier WHERE status<>'inactive'" :
                    "SELECT customer_id id,customer_name name,customer_code code FROM erp_customer WHERE status=1";
            output.put("partners",db.queryForList("SELECT * FROM ("+sql+") p WHERE name LIKE ? OR code LIKE ? OR id=? ORDER BY id=? DESC,id DESC LIMIT 80",
                    search,search,partnerId,partnerId));
        }
        output.put("today",db.queryForObject("SELECT CAST(CURRENT_DATE AS CHAR)",String.class));
        return output;
    }

    public List<Map<String,Object>> requests() {
        return db.queryForList("""
                SELECT r.id,r.product_id productId,p.product_name productName,p.product_code productCode,r.warehouse_id warehouseId,
                w.warehouse_name warehouseName,r.quantity,r.reason,u.nick_name owner,CAST(r.created_at AS CHAR) createdAt
                FROM erp_purchase_request r JOIN erp_product p ON p.product_id=r.product_id
                JOIN erp_warehouse w ON w.id=r.warehouse_id LEFT JOIN sys_user u ON u.user_id=r.owner_id
                WHERE r.order_id IS NULL AND r.rfq_id IS NULL ORDER BY r.created_at
                """);
    }

    public Map<String,Object> list(Kind kind,String state,String keyword,Long partnerId,int current,boolean finance,long actor) {
        var where=new StringBuilder(" WHERE 1=1");
        var args=new ArrayList<Object>();
        if (kind!=null) { where.append(" AND o.kind=?"); args.add(kind.name()); }
        if (partnerId!=null) { where.append(" AND o.partner_id=?"); args.add(partnerId); }
        if (finance) where.append(" AND EXISTS(SELECT 1 FROM erp_trade_entry x WHERE x.order_id=o.id)");
        switch (state) {
            case "", "ALL" -> {}
            case "OPEN" -> where.append(" AND o.state IN ('APPROVED','PARTIAL')");
            case "REVIEW" -> { where.append(" AND o.state='PENDING' AND o.owner_id<>?"); args.add(actor); }
            case "RECEIVABLE" -> where.append(" AND ((o.kind='SALE' AND o.posted>o.settled) OR (o.kind='PURCHASE' AND o.posted<o.settled))");
            case "PAYABLE" -> where.append(" AND ((o.kind='PURCHASE' AND o.posted>o.settled) OR (o.kind='SALE' AND o.posted<o.settled))");
            case "UNPAID" -> where.append(" AND o.posted>o.settled");
            case "REFUND" -> where.append(" AND o.posted<o.settled");
            case "SETTLED" -> where.append(" AND o.posted=o.settled");
            case "OVERDUE" -> where.append(" AND o.posted<>o.settled AND o.due_on<CURRENT_DATE");
            default -> { where.append(" AND o.state=?"); args.add(state); }
        }
        if (!keyword.isBlank()) {
            where.append("""
                     AND (o.order_no LIKE ? OR o.partner_name LIKE ? OR o.reason LIKE ? OR EXISTS(
                     SELECT 1 FROM erp_trade_line l WHERE l.order_id=o.id AND l.revision=o.revision
                     AND (l.product_code LIKE ? OR l.product_name LIKE ?)))
                    """);
            args.addAll(Collections.nCopies(5,"%"+text(keyword,100)+"%"));
        }
        var total=db.queryForObject("SELECT COUNT(*) FROM erp_trade_order o"+where,Long.class,args.toArray());
        var rows=db.queryForList("""
                SELECT o.id,o.order_no orderNo,o.kind,o.state,o.revision,o.owner_id ownerId,u.nick_name owner,
                o.partner_id partnerId,o.partner_name partnerName,CAST(o.delivery_on AS CHAR) deliveryOn,
                CAST(o.due_on AS CHAR) dueOn,CAST(o.created_at AS CHAR) createdAt,o.total,o.posted,o.settled,
                o.posted-o.settled outstanding,IF(o.posted=o.settled,0,GREATEST(0,DATEDIFF(CURRENT_DATE,o.due_on))) overdueDays,
                (SELECT SUM(l.quantity-l.fulfilled) FROM erp_trade_line l WHERE l.order_id=o.id AND l.revision=o.revision) remaining
                FROM erp_trade_order o LEFT JOIN sys_user u ON u.user_id=o.owner_id
                """+where+" ORDER BY o.created_at DESC,o.id LIMIT 20 OFFSET "+Math.max(0L,(long)current-1)*20,args.toArray());
        return Map.of("records",rows,"total",total);
    }

    public Map<String,Object> detail(Kind kind,String id,long actor,boolean finance,boolean customer) {
        var o=orders.order(id,kind,false);
        var data=new LinkedHashMap<String,Object>();
        data.put("order",o);
        data.put("mine",o.ownerId()==actor);
        data.put("lines",orders.lines(o));
        data.put("reviews",db.queryForList("""
                SELECT r.revision,r.state,r.comment,r.instance_id instanceId,u.nick_name reviewer,
                CAST(r.submitted_at AS CHAR) submittedAt,CAST(r.decided_at AS CHAR) decidedAt,
                CAST(r.snapshot AS CHAR) snapshot
                FROM erp_trade_review r LEFT JOIN sys_user u ON u.user_id=r.reviewer_id
                WHERE r.order_id=? ORDER BY r.revision DESC
                """,id));
        data.put("movements",db.queryForList("""
                SELECT m.business_no businessNo,m.original_no originalNo,l.product_name productName,l.warehouse_name warehouseName,
                m.line_id lineId,m.quantity,m.quantity*l.price amount,e.note,e.actor_name actor,CAST(e.created_at AS CHAR) createdAt,
                m.quantity-COALESCE((SELECT SUM(t.quantity) FROM erp_trade_movement t WHERE t.original_no=m.business_no),0) returnable
                FROM erp_trade_movement m JOIN erp_trade_entry e ON e.id=m.entry_id JOIN erp_trade_line l ON l.id=m.line_id
                WHERE e.order_id=? ORDER BY e.created_at DESC,m.business_no
                """,id));
        if (finance) data.put("entries",db.queryForList("""
                SELECT id,event_type eventType,amount,note,actor_name actor,CAST(created_at AS CHAR) createdAt
                FROM erp_trade_entry WHERE order_id=? ORDER BY created_at,id
                """,id));
        if (customer && o.kind()==Kind.SALE) data.put("followups",db.queryForList("""
                SELECT followup_content content,followup_person person,CAST(followup_time AS CHAR) atTime
                FROM erp_customer_followup WHERE customer_id=? ORDER BY followup_id DESC LIMIT 20
                """,o.partnerId()));
        data.put("history",history(o.kind(),o.partnerId()));
        return data;
    }

    public Map<String,Object> history(Kind kind,long partnerId) {
        var result=new LinkedHashMap<String,Object>();
        result.put("stats",db.queryForMap("""
                SELECT COUNT(*) orders,COALESCE(SUM(posted),0) net,
                COUNT(IF(state='COMPLETED' AND DATE(completed_at)<=delivery_on,1,NULL)) onTime,
                COUNT(IF(state='COMPLETED' OR (state IN ('PARTIAL','APPROVED') AND delivery_on<CURRENT_DATE),1,NULL)) assessed
                FROM erp_trade_order WHERE kind=? AND partner_id=? AND state IN ('APPROVED','PARTIAL','COMPLETED','CLOSED')
                """,kind.name(),partnerId));
        result.put("lines",db.queryForList("""
                SELECT o.id,o.order_no orderNo,o.state,CAST(o.delivery_on AS CHAR) deliveryOn,l.product_name productName,
                l.product_code productCode,l.price,l.fulfilled,l.returned FROM erp_trade_order o
                JOIN erp_trade_line l ON o.id=l.order_id AND l.revision=o.revision
                WHERE o.kind=? AND o.partner_id=? AND o.state IN ('APPROVED','PARTIAL','COMPLETED','CLOSED')
                ORDER BY o.created_at DESC,l.id LIMIT 20
                """,kind.name(),partnerId));
        return result;
    }
}
