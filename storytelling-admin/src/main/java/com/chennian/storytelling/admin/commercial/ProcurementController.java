package com.chennian.storytelling.admin.commercial;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.chennian.storytelling.admin.trade.TradeOrders;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static com.chennian.storytelling.admin.commercial.Commercial.*;
import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@Profile({"acceptance","business"})
@RequestMapping("/erp/procurement")
@RequiredArgsConstructor
@Transactional
public class ProcurementController {
    private final JdbcTemplate db;
    private final TradeOrders orders;
    public record Invitation(UUID id, List<UUID> requestIds,LocalDate neededOn) {}
    public record Bid(long supplierId,BigDecimal price,BigDecimal taxRate,LocalDate deliveryOn,String note) {}
    public record Split(long supplierId,int quantity) {}
    public record Award(String reason,LocalDate dueOn,List<Split> lines) {}
    private record Demand(long product,long warehouse,int quantity) {}
    private record Offer(BigDecimal price,LocalDate delivery) {}

    private static final String USED="""
            SELECT a.rfq_id,SUM(IF(o.state='CLOSED',l.fulfilled,a.quantity)) allocated
            FROM erp_rfq_award a JOIN erp_trade_order o ON o.id=a.order_id
            JOIN erp_trade_line l ON l.order_id=o.id AND l.revision=o.revision GROUP BY a.rfq_id
            """;
    // Same denominator as the partner history in TradeQueries. Never count
    // an outstanding supplier twice when an order has several product lines.
    private static final String PERFORMANCE="""
            SELECT o.partner_id,COUNT(*) orders,SUM(o.posted) posted,
                   COUNT(IF(o.state='COMPLETED' AND DATE(o.completed_at)<=o.delivery_on,1,NULL)) onTime,
                   COUNT(IF(o.state='COMPLETED' OR (o.state IN ('PARTIAL','APPROVED') AND o.delivery_on<CURRENT_DATE),1,NULL)) assessed,
                   SUM(t.received) received,SUM(t.returned) returned
            FROM erp_trade_order o JOIN (
                SELECT order_id,revision,SUM(fulfilled) received,SUM(returned) returned FROM erp_trade_line
                GROUP BY order_id,revision
            ) t ON t.order_id=o.id AND t.revision=o.revision
            WHERE o.kind='PURCHASE' AND o.state IN ('APPROVED','PARTIAL','COMPLETED','CLOSED')
            GROUP BY o.partner_id
            """;
    private static final String PURCHASES="""
            SELECT a.rfq_id rfqId,r.rfq_no rfqNo,a.contract_no contractNo,a.supplier_id supplierId,
                   o.partner_name supplierName,a.quantity,a.reason,o.id orderId,o.state,o.order_no orderNo,
                   CAST(o.delivery_on AS CHAR) deliveryOn,CAST(o.due_on AS CHAR) dueOn,o.total,o.posted,o.settled,
                   l.price,l.product_name productName,l.fulfilled,l.returned
            FROM erp_rfq_award a JOIN erp_rfq r ON r.id=a.rfq_id
            JOIN erp_trade_order o ON o.id=a.order_id
            JOIN erp_trade_line l ON l.order_id=o.id AND l.revision=o.revision
            """;

    @SaCheckPermission("erp:rfq:list")
    @GetMapping("/rfqs")
    public ServerResponseEntity<?> list(@RequestParam(defaultValue="") String keyword,
                                        @RequestParam(defaultValue="1") int current) {
        var term="%"+text(keyword,100)+"%";
        var from="""
                FROM erp_rfq r JOIN erp_product p ON p.product_id=r.product_id JOIN erp_warehouse w ON w.id=r.warehouse_id
                LEFT JOIN (
                """+USED+"""
                ) t ON t.rfq_id=r.id
                WHERE r.rfq_no LIKE ? OR p.product_name LIKE ? OR p.product_code LIKE ?
                """;
        var total=db.queryForObject("SELECT COUNT(*) "+from,Long.class,term,term,term);
        var records=db.queryForList("""
                SELECT r.id,r.rfq_no rfqNo,r.owner_id ownerId,r.quantity,r.product_id productId,
                       p.product_name productName,w.warehouse_name warehouseName,CAST(r.needed_on AS CHAR) neededOn,
                       (r.cancelled_at IS NOT NULL) cancelled,r.quantity-COALESCE(t.allocated,0) remaining,
                       (SELECT COUNT(*) FROM erp_rfq_bid b WHERE b.rfq_id=r.id) bids
                """+from+" ORDER BY r.created_at DESC,r.id LIMIT 20 OFFSET "+Math.max(0L,((long)current-1)*20),term,term,term);
        return success(Map.of("records",records,"total",total,"me",actor(),"today",today(db)));
    }

    @SaCheckPermission({"erp:rfq:list","erp:rfq:edit","erp:purchase:list"})
    @PostMapping("/rfqs")
    public ServerResponseEntity<?> create(@RequestBody Invitation input) {
        String code=no("XJ",input.id);
        check(input.neededOn!=null && input.requestIds!=null && !input.requestIds.isEmpty()
                && input.requestIds.size()<=100 && !input.requestIds.contains(null)
                && input.requestIds.size()==new HashSet<>(input.requestIds).size(),"请勾选 1 至 100 个不同的需求并指定交期");
        String key=input.id.toString();
        var ids=input.requestIds.stream().map(UUID::toString).sorted().toList();
        String in=String.join(",",Collections.nCopies(ids.size(),"?"));
        var rows=db.query("""
                SELECT product_id,warehouse_id,quantity FROM erp_purchase_request
                WHERE order_id IS NULL AND rfq_id IS NULL AND id IN (
                """+in+") ORDER BY id FOR UPDATE",(r,n)->new Demand(r.getLong(1),r.getLong(2),r.getInt(3)),ids.toArray());
        check(rows.size()==ids.size(),"需求已转采购单或已在询价");
        var demand=rows.getFirst();
        check(rows.stream().allMatch(r->r.product==demand.product && r.warehouse==demand.warehouse),"只能合并同商品、同收货仓的需求");
        long count=rows.stream().mapToLong(Demand::quantity).sum();
        check(count<=Integer.MAX_VALUE,"合计申请数量过大");
        db.update("""
                INSERT INTO erp_rfq(id,rfq_no,owner_id,product_id,warehouse_id,quantity,needed_on)
                VALUES(?,?,?,?,?,?,?)
                """,key,code,actor(),demand.product,demand.warehouse,count,input.neededOn);
        for (String id:ids) {
            check(db.update("UPDATE erp_purchase_request SET rfq_id=? WHERE id=? AND order_id IS NULL AND rfq_id IS NULL",
                    key,id)==1,"采购需求状态已变化");
        }
        return success(Map.of("id",key,"rfqNo",code,"quantity",count));
    }

    @SaCheckPermission("erp:rfq:list")
    @GetMapping("/rfqs/{id}")
    public ServerResponseEntity<?> detail(@PathVariable UUID id) {
        String key=id.toString();
        var requests=db.queryForList("""
                SELECT r.id,r.reason,r.quantity,u.nick_name owner FROM erp_purchase_request r
                LEFT JOIN sys_user u ON u.user_id=r.owner_id WHERE r.rfq_id=? ORDER BY r.created_at,r.id
                """,key);
        var bids=db.queryForList("""
                SELECT b.supplier_id supplierId,s.supplier_name supplierName,b.price,b.tax_rate taxRate,
                       ROUND(b.price/(1+b.tax_rate/100),2) netPrice,CAST(b.delivery_on AS CHAR) deliveryOn,b.note,
                       COALESCE(t.onTime,0) onTime,COALESCE(t.assessed,0) assessed
                FROM erp_rfq_bid b JOIN erp_supplier s ON s.supplier_id=b.supplier_id
                LEFT JOIN (
                """+PERFORMANCE+"""
                ) t ON t.partner_id=b.supplier_id WHERE b.rfq_id=?
                ORDER BY b.price,b.delivery_on,b.supplier_id
                """,key);
        return success(Map.of("requests",requests,"bids",bids,"awards",db.queryForList(PURCHASES+
                " WHERE a.rfq_id=? ORDER BY a.created_at,a.order_id",key)));
    }

    private Map<String,Object> locked(String key) {
        var row=single(db.queryForList("""
                SELECT owner_id,product_id,warehouse_id,quantity FROM erp_rfq WHERE id=? AND cancelled_at IS NULL FOR UPDATE
                """,key));
        check(number(row,"owner_id")==actor() || StpUtil.hasPermission("*:*:*"),"仅询价负责人可以操作");
        return row;
    }

    private long remaining(Map<String,Object> row,String key) {
        return number(row,"quantity")-db.queryForObject(
                "SELECT COALESCE(MAX(allocated),0) FROM ("+USED+") t WHERE t.rfq_id=?",Long.class,key);
    }

    @SaCheckPermission({"erp:rfq:list","erp:rfq:edit"})
    @PostMapping("/rfqs/{id}/cancel")
    public ServerResponseEntity<?> cancel(@PathVariable UUID id) {
        String key=id.toString();
        locked(key);
        check(db.queryForObject("SELECT COUNT(*) FROM erp_rfq_award WHERE rfq_id=?",Integer.class,key)==0,
                "已定标询价单不能撤销");
        db.update("UPDATE erp_purchase_request SET rfq_id=NULL WHERE rfq_id=?",key);
        db.update("UPDATE erp_rfq SET cancelled_at=CURRENT_TIMESTAMP(3) WHERE id=?",key);
        return success(key);
    }

    @SaCheckPermission({"erp:rfq:list","erp:rfq:edit"})
    @PostMapping("/rfqs/{id}/bids")
    public ServerResponseEntity<?> bid(@PathVariable UUID id,@RequestBody Bid input) {
        String key=id.toString();
        check(remaining(locked(key),key)>0,"已完成定标");
        money(input.price);
        money(input.taxRate);
        check(input.deliveryOn!=null && input.taxRate.compareTo(BigDecimal.valueOf(100))<=0,"请填写交期和 0–100 的税率");
        check(db.queryForObject("SELECT COUNT(*) FROM erp_rfq_bid WHERE rfq_id=? AND supplier_id=?",Integer.class,key,
                input.supplierId)==0,"该供应商已提交报价");
        check(db.update("""
                INSERT INTO erp_rfq_bid(rfq_id,supplier_id,price,tax_rate,delivery_on,note)
                SELECT ?,supplier_id,?,?,?,? FROM erp_supplier WHERE supplier_id=? AND status<>'inactive'
                """,key,input.price,input.taxRate,input.deliveryOn,text(input.note,300),input.supplierId)==1,"供应商已停用");
        return success(key);
    }

    static void checkSplit(List<Split> lines,long remaining) {
        check(lines!=null && !lines.isEmpty() && lines.size()<=50,"请指定 1 至 50 家中标供应商");
        var unique=new HashSet<Long>();
        long total=0;
        for (var split:lines) {
            check(split!=null && split.quantity>0 && unique.add(split.supplierId),"请核对正数数量，同一供应商只能分配一次");
            total+=split.quantity;
        }
        check(total==remaining,"分配总数必须等于待定标数量");
    }

    @SaCheckPermission({"erp:rfq:list","erp:rfq:edit","erp:trade:edit","erp:purchase:list"})
    @PostMapping("/rfqs/{id}/award")
    public ServerResponseEntity<?> award(@PathVariable UUID id,@RequestBody Award input) {
        String key=id.toString();
        var row=locked(key);
        checkSplit(input.lines,remaining(row,key));
        String reason=required(input.reason,300);
        var result=new ArrayList<TradeOrders.Order>();
        BigDecimal total=BigDecimal.ZERO;
        for (var line:input.lines) {
            var offer=single(db.query("""
                    SELECT price,delivery_on FROM erp_rfq_bid WHERE rfq_id=? AND supplier_id=?
                    """,(r,n)->new Offer(r.getBigDecimal(1),r.getObject(2,LocalDate.class)),key,line.supplierId));
            check(input.dueOn!=null && !input.dueOn.isBefore(offer.delivery),"付款到期日不能早于任一中标交期");
            var item=new TradeOrders.Item(number(row,"product_id"),number(row,"warehouse_id"),line.quantity,offer.price);
            var orderId=UUID.randomUUID();
            String contractNo=no("CGHT",orderId);
            var draft=new TradeOrders.Draft(orderId,0,line.supplierId,offer.delivery,input.dueOn,
                    "采购合同 "+contractNo+" · "+reason,List.of(item),null);
            var order=orders.save(TradeOrders.Kind.PURCHASE,draft,actor());
            db.update("""
                    INSERT INTO erp_rfq_award(order_id,rfq_id,supplier_id,contract_no,quantity,reason)
                    VALUES(?,?,?,?,?,?)
                    """,order.id(),key,line.supplierId,contractNo,line.quantity,reason);
            result.add(order);
            total=total.add(order.total());
        }
        return success(Map.of("orders",result,"total",total));
    }

    @SaCheckPermission("erp:rfq:list")
    @GetMapping("/performance")
    public ServerResponseEntity<?> performance(@RequestParam(defaultValue="") String keyword) {
        var term="%"+text(keyword,100)+"%";
        return success(db.queryForList("""
                SELECT s.supplier_id supplierId,s.supplier_code supplierCode,s.supplier_name supplierName,
                       COALESCE(t.orders,0) orders,COALESCE(t.onTime,0) onTime,COALESCE(t.assessed,0) assessed,
                       COALESCE(t.posted,0) posted,COALESCE(t.received,0) received,COALESCE(t.returned,0) returned
                FROM erp_supplier s LEFT JOIN (
                """+PERFORMANCE+"""
                ) t ON t.partner_id=s.supplier_id WHERE s.supplier_code LIKE ? OR s.supplier_name LIKE ?
                ORDER BY posted DESC,s.supplier_id DESC LIMIT 100
                """,term,term));
    }

    @SaCheckPermission("erp:rfq:list")
    @GetMapping("/contracts")
    public ServerResponseEntity<?> contracts(@RequestParam long supplierId) {
        return success(db.queryForList(PURCHASES+" WHERE a.supplier_id=? ORDER BY a.created_at DESC,a.order_id",supplierId));
    }
}
