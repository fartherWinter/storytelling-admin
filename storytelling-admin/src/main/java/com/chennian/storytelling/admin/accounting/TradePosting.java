package com.chennian.storytelling.admin.accounting;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

import static com.chennian.storytelling.admin.accounting.BookService.*;
import static java.math.BigDecimal.ZERO;

/** Read committed business facts, in stock log order. Record both valuation and journal in one transaction. */
@Service
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@Transactional
public class TradePosting {
    private final JdbcTemplate db;
    private final BookService books;
    static final String LABOR="""
            FROM erp_ops_charge c LEFT JOIN erp_fin_source s ON s.source=CONCAT('LAB:',c.id)
            WHERE c.kind='TIME' AND c.state='APPROVED' AND s.source IS NULL
            """;
    static final String COMPLETED="""
            FROM erp_ops_job j LEFT JOIN erp_fin_source s ON s.source=CONCAT('WIP:',j.id)
            WHERE j.state='DONE' AND s.source IS NULL
            """;
    private static final String PENDING="""
            SELECT i.id,i.product_id productId,i.warehouse_id warehouseId,i.product_name product,i.warehouse_name warehouse,
                i.document_number document,i.change_quantity quantity,i.before_quantity beforeQty,i.after_quantity afterQty,
                i.operation_type operation,i.reason,m.original_no original,l.price,o.kind,o.order_no orderNo,o.partner_id partner
            FROM erp_inventory_log i LEFT JOIN erp_fin_source s ON s.source=CONCAT('I:',i.id)
            LEFT JOIN erp_trade_movement m ON m.business_no=i.document_number
            LEFT JOIN erp_trade_line l ON l.id=m.line_id LEFT JOIN erp_trade_order o ON o.id=l.order_id
            WHERE s.source IS NULL ORDER BY i.id
            """;
    public Map<String,Object> overview(String period,boolean showOrder) {
        return Map.of("pending",db.queryForList(PENDING),
                "pendingLabor",db.queryForObject("SELECT COUNT(*) "+LABOR,Integer.class),
                "pendingJobs",db.queryForObject("SELECT COUNT(*) "+COMPLETED,Integer.class),
                "gross",db.queryForObject("SELECT COALESCE(SUM(revenue-cost),0) FROM erp_fin_cost WHERE period=?",BigDecimal.class,period),
                "stocks",db.queryForList("""
                    SELECT s.*,p.product_name product,w.warehouse_name warehouse,ROUND(valuation/NULLIF(quantity,0),6) average
                    FROM erp_fin_stock s JOIN erp_product p ON p.product_id=s.product_id JOIN erp_warehouse w ON w.id=s.warehouse_id
                    WHERE s.quantity>0 ORDER BY product,warehouse
                    """),
                "costs",db.queryForList("""
                    SELECT c.*,p.product_name product,w.warehouse_name warehouse,c.revenue-c.cost profit,l.order_id orderId
                    FROM erp_fin_cost c JOIN erp_product p ON p.product_id=c.product_id JOIN erp_warehouse w ON w.id=c.warehouse_id
                    LEFT JOIN erp_trade_movement m ON m.business_no=c.business_no AND ?=1
                    LEFT JOIN erp_trade_line l ON l.id=m.line_id
                    WHERE c.period=? ORDER BY c.log_id DESC LIMIT 500
                    """,showOrder,period),
                "pendingCash",db.queryForObject("""
                    SELECT COUNT(*) FROM erp_trade_entry e LEFT JOIN erp_fin_source s ON s.source=CONCAT('T:',e.id)
                    WHERE s.source IS NULL AND e.event_type IN ('SETTLE','REFUND')
                    """,Integer.class));
    }
    static BigDecimal slice(BigDecimal total,int before,int out) {
        require(out>0 && out<=before && total.signum()>=0,"成本数量与库存不符");
        return out==before?total:total.multiply(BigDecimal.valueOf(out)).divide(BigDecimal.valueOf(before),2,RoundingMode.HALF_UP);
    }
    private BigDecimal returned(String original,int qty,BigDecimal fallback) {
        var rows=db.queryForList("SELECT log_id,remaining,remainder FROM erp_fin_cost WHERE business_no=? FOR UPDATE",original);
        if(rows.isEmpty()) {
            require(fallback!=null,"启用前的销售退回需要确认原成本");
            return money(fallback).multiply(BigDecimal.valueOf(qty));
        }
        var row=rows.getFirst();
        var amount=slice(decimal(row.get("remainder")),Math.toIntExact(number(row.get("remaining"))),qty);
        db.update("UPDATE erp_fin_cost SET remaining=remaining-?,remainder=remainder-? WHERE log_id=?",qty,amount,row.get("log_id"));
        return amount;
    }
    public void sync(Map<Long,BigDecimal> unitCosts,long actor) {
        String period=books.current();
        for(var charge:db.queryForList("SELECT c.id,c.job_id,c.project_id,c.amount "+LABOR)) {
            var amount=decimal(charge.get("amount"));
            String job=Objects.toString(charge.get("job_id"),""),key="LAB:"+charge.get("id");
            if(amount.signum()>0) books.post(key,"已批工时 "+charge.get("id"),List.of(
                    new Line(job.isEmpty()?"6602":"5001",amount,ZERO,job,"",Objects.toString(charge.get("project_id"),""),""),
                    line("2211",amount.negate())),actor);
            db.update("INSERT INTO erp_fin_source(source,period) VALUES(?,?)",key,period);
        }
        Map<String,BigDecimal> transfers=new HashMap<>();
        for(var r:db.queryForList(PENDING)) {
            long id=number(r.get("id"));
            String key="I:"+id,doc=r.get("document").toString();
            int qty=Math.toIntExact(number(r.get("quantity")));
            if(qty!=0) stock(r,key,period,doc,qty,transfers,unitCosts.get(id),actor);
            db.update("INSERT INTO erp_fin_source(source,period) VALUES(?,?)",key,period);
        }
        require(transfers.isEmpty(),"调拨成本缺少调入记录");
        for(var job:db.queryForList("SELECT j.id "+COMPLETED,String.class)) {
            var rest=productionCost(job).subtract(finished(job));
            require(rest.signum()>=0,"已入库金额超出工单实际成本："+job);
            if(rest.signum()>0) books.post("WIP:"+job,"工单报废损失 "+job,
                    List.of(line("6401",rest,job,""),line("5001",rest.negate(),job,"")),actor);
            db.update("INSERT INTO erp_fin_source(source,period) VALUES(?,?)","WIP:"+job,period);
        }
        for(var e:db.queryForList("""
                SELECT e.id,e.amount,e.event_type,o.kind,o.partner_id,o.order_no
                FROM erp_trade_entry e JOIN erp_trade_order o ON o.id=e.order_id
                LEFT JOIN erp_fin_source s ON s.source=CONCAT('T:',e.id)
                WHERE s.source IS NULL AND e.event_type IN ('SETTLE','REFUND') ORDER BY e.created_at
                """)) {
            String key="T:"+e.get("id");
            boolean sale="SALE".equals(e.get("kind"));
            BigDecimal cash=decimal(e.get("amount"));
            if(sale=="REFUND".equals(e.get("event_type"))) cash=cash.negate();
            books.post(key,"原单核销 "+e.get("order_no"),List.of(line("1002",cash,"","OPERATING"),
                    line(sale?"1122":"2202",cash.negate(),e.get("kind")+":"+e.get("partner_id"),"")),actor);
            db.update("INSERT INTO erp_fin_source(source,period) VALUES(?,?)",key,period);
        }
    }
    private BigDecimal productionCost(String job) {
        return db.queryForObject("""
                SELECT COALESCE((SELECT SUM(-c.cost) FROM erp_fin_cost c JOIN erp_ops_stock s USING(business_no)
                                  WHERE s.job_id=? AND s.action IN ('I','R')),0)
                    + COALESCE((SELECT SUM(c.amount) FROM erp_ops_charge c JOIN erp_fin_source s ON s.source=CONCAT('LAB:',c.id)
                                WHERE c.job_id=? AND c.kind='TIME' AND s.opening=0),0)
                """,BigDecimal.class,job,job);
    }
    private BigDecimal finished(String job) {
        return db.queryForObject("""
                SELECT COALESCE(SUM(c.cost),0) FROM erp_fin_cost c JOIN erp_ops_stock s USING(business_no)
                WHERE s.job_id=? AND s.action='F'
                """,BigDecimal.class,job);
    }
    private BigDecimal workValue(String job,String doc,int qty) {
        if(doc.startsWith("OP:F:")) {
            int total=db.queryForObject("SELECT qty FROM erp_ops_job WHERE id=?",Integer.class,job);
            int prior=db.queryForObject("""
                    SELECT COALESCE(SUM(c.quantity),0) FROM erp_fin_cost c JOIN erp_ops_stock s USING(business_no)
                    WHERE s.job_id=? AND s.action='F'
                    """,Integer.class,job);
            return slice(productionCost(job),total,Math.addExact(prior,qty)).subtract(finished(job));
        }
        // Consume the original issue layers in order within this job, item and lot.
        BigDecimal result=ZERO;
        for(var issue:db.queryForList("""
                SELECT c.remaining,c.business_no FROM erp_fin_cost c JOIN erp_ops_stock s USING(business_no)
                JOIN erp_ops_stock r ON s.job_id=r.job_id AND s.lot=r.lot AND s.product_id=r.product_id
                WHERE r.business_no=? AND s.action='I' AND c.remaining>0 ORDER BY c.log_id FOR UPDATE
                """,doc)) {
            int used=Math.min(qty,Math.toIntExact(number(issue.get("remaining"))));
            result=result.add(returned(issue.get("business_no").toString(),used,null));
            qty-=used;
            if(qty==0) return result;
        }
        throw new com.chennian.storytelling.common.exception.ServiceException("退料超过原批次已领用数量："+doc);
    }
    private void stock(Map<String,Object> r,String key,String period,String doc,int qty,Map<String,BigDecimal> transfers,
                       BigDecimal unitCost,long actor) {
        Object product=r.get("productId"),warehouse=r.get("warehouseId");
        int before=Math.toIntExact(number(r.get("beforeQty"))),after=Math.toIntExact(number(r.get("afterQty")));
        db.update("INSERT IGNORE INTO erp_fin_stock VALUES(?,?,0,0)",product,warehouse);
        var last=db.queryForMap("SELECT * FROM erp_fin_stock WHERE product_id=? AND warehouse_id=? FOR UPDATE",product,warehouse);
        require(before==number(last.get("quantity")),"计价记录与原库存数量不符："+doc);
        BigDecimal balance=decimal(last.get("valuation")),sales=null,cost;
        boolean sale="SALE".equals(r.get("kind")),purchase="PURCHASE".equals(r.get("kind"));
        boolean transfer=number(r.get("operation"))==3;
        String job=db.queryForList("SELECT job_id FROM erp_ops_stock WHERE business_no=? AND action IN ('I','R','F')",
                String.class,doc).stream().findFirst().orElse(null);
        String transferKey=doc+":"+product;
        var lines=new ArrayList<Line>();
        if(qty<0) cost=slice(balance,before,-qty).negate();
        else if(purchase) cost=decimal(r.get("price")).multiply(BigDecimal.valueOf(qty));
        else if(sale) cost=returned(r.get("original").toString(),qty,unitCost);
        else if(transfer) {
            cost=transfers.remove(transferKey);
            require(cost!=null,"缺少调出成本："+doc);
        } else if(job!=null) cost=workValue(job,doc,qty);
        else {
            require(unitCost!=null,"请填写入库单价："+doc);
            cost=money(unitCost).multiply(BigDecimal.valueOf(qty));
        }
        if(transfer && qty<0) transfers.put(transferKey,cost.negate());
        db.update("UPDATE erp_fin_stock SET quantity=?,valuation=? WHERE product_id=? AND warehouse_id=?",
                after,balance.add(cost),product,warehouse);
        add(lines,line("1405",cost,warehouse.toString(),""));
        if(transfer) {
            if(qty>0) {
                var source=db.queryForObject("""
                        SELECT warehouse_id FROM erp_inventory_log WHERE document_number=? AND product_id=? AND change_quantity<0
                        """,Long.class,doc,product);
                add(lines,line("1405",cost.negate(),source.toString(),""));
            } else lines.clear();
        } else if(sale) {
            sales=decimal(r.get("price")).multiply(BigDecimal.valueOf(-qty));
            add(lines,line("1122",sales,"SALE:"+r.get("partner"),""));
            add(lines,line("6001",sales.negate()));
            add(lines,line("6401",cost.negate()));
        } else if(purchase) {
            BigDecimal bill=decimal(r.get("price")).multiply(BigDecimal.valueOf(qty));
            add(lines,line("2202",bill.negate(),"PURCHASE:"+r.get("partner"),""));
            add(lines,line("6401",bill.subtract(cost)));
        } else {
            add(lines,line(job!=null?"5001":qty>0?"6051":"6602",cost.negate(),job,""));
        }
        books.post(key,"库存计价 "+Objects.toString(r.get("orderNo"),doc),lines,actor);
        db.update("""
                INSERT INTO erp_fin_cost(log_id,business_no,product_id,warehouse_id,period,quantity,cost,revenue,remaining,remainder)
                VALUES(?,?,?,?,?,?,?,?,?,?)
                """,r.get("id"),doc,product,warehouse,period,qty,sale?cost.negate():cost,sales,Math.max(0,-qty),cost.abs());
    }
}
