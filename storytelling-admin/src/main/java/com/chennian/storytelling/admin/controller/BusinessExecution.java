package com.chennian.storytelling.admin.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import static com.chennian.storytelling.admin.controller.BusinessProjection.*;

@Repository
@Profile({"acceptance","business"})
@RequiredArgsConstructor
class BusinessExecution {
    private final JdbcTemplate db;

    record Window(LocalDateTime from,LocalDateTime asOf,LocalDateTime until,int day,boolean partial) {
        static Window of(LocalDateTime from,LocalDateTime now,int horizon){
            var end=from.toLocalDate().plusDays(horizon).atStartOfDay();
            boolean partial=now.isBefore(end);
            int day=partial?1+(int)ChronoUnit.DAYS.between(from.toLocalDate(),now.toLocalDate()):horizon;
            // MySQL events and the review clock are both DATETIME(3); include the sampled millisecond.
            return new Window(from,now,partial?now.plusNanos(1_000_000):end,day,partial);
        }
    }
    record Access(boolean jobs,boolean purchases,boolean sales) {
        boolean includes(String kind){
            return switch(kind){case "MAKE"->jobs;case "PURCHASE"->purchases;case "SALE"->sales;default->false;};
        }
    }
    record Link(String product,String request,String child,String orderId,String number,String state,Long received) {}
    record Actual(String id,String state,Integer stage,long quantity,BigDecimal amount,String last,boolean cancelled) {}
    record Row(String document,String kind,String key,String product,String warehouse,String due,long required,
               long expected,long stress,Long actual,Long difference,BigDecimal amount,String last,String status,
               String currentState,Integer stage,List<Link> links) {}

    List<Row> review(Snapshot snapshot,Shock shock,int horizon,Window window,Access access){
        var baseline=analyze(snapshot,horizon,Shock.BASE);
        var stress=analyze(snapshot,horizon,shock);
        var items=snapshot.items().stream().filter(i->access.includes(i.kind())&&i.day()<horizon).toList();
        var jobs=new LinkedHashSet<String>();
        var orders=new LinkedHashSet<String>();
        for(var i:items){
            if(i.kind().equals("MAKE"))jobs.add(i.document());
            else orders.add(i.document());
        }
        var actual=new HashMap<Document,Actual>();
        var links=new HashMap<String,List<Link>>();
        if(!jobs.isEmpty())production(jobs,window,access.purchases,actual,links);
        if(!orders.isEmpty())trade(orders,window,actual);
        var rows=new ArrayList<Row>();
        for(var item:items){
            var key=new Document(item.document(),item.kind(),item.key());
            var fact=actual.get(key);
            var original=item.source();
            if(original!=null&&fact!=null&&!original.id().equals(fact.id))fact=null;
            var due=LocalDate.parse(snapshot.date()).plusDays(item.day());
            long expected=baseline.expected(key,window.day);
            String status;
            if(fact==null)status="无法匹配";
            else if(fact.cancelled)status="已作废";
            else if(fact.quantity>=item.qty())status="已完成";
            else if(fact.quantity==0&&item.day()>=window.day)status="未到期";
            else status=window.partial?"进行中":"期末未足额履约";
            rows.add(new Row(item.document(),item.kind(),item.key(),original==null?null:original.product(),
                    original==null?null:original.warehouse(),due.toString(),item.qty(),expected,stress.expected(key,window.day),
                    fact==null?null:fact.quantity,fact==null?null:fact.quantity-expected,
                    fact==null?null:fact.amount,fact==null?null:fact.last,status,fact==null?null:fact.state,
                    fact==null?null:fact.stage,fact==null?List.of():links.getOrDefault(item.document(),List.of())));
        }
        return rows;
    }

    private void production(Set<String> jobs,Window window,boolean purchaseAccess,
                            Map<Document,Actual> facts,Map<String,List<Link>> links){
        var marks=String.join(",",Collections.nCopies(jobs.size(),"?"));
        var args=new ArrayList<Object>(List.of(window.until,window.from,window.until));
        args.addAll(jobs);
        db.query("""
            SELECT j.id,CONCAT(b.product_id,':',j.warehouse_id),j.state,j.stage,COALESCE(SUM(s.qty),0),
              CAST(MAX(s.created_at) AS CHAR),j.state='CANCELLED' AND EXISTS (
                SELECT 1 FROM erp_ops_event e WHERE e.action='MRP_cancel' AND e.completed=1 AND e.created_at<?
                AND JSON_UNQUOTE(JSON_EXTRACT(e.payload,'$.jobId'))=j.id)
            FROM erp_ops_job j JOIN erp_ops_bom b ON b.id=j.bom_id
            LEFT JOIN erp_ops_stock s ON s.job_id=j.id AND s.action='F' AND s.created_at>=? AND s.created_at<?
            WHERE j.id IN (%s) GROUP BY j.id,b.product_id
            """.formatted(marks),rs->{
                facts.put(new Document(rs.getString(1),"MAKE",rs.getString(2)),
                        new Actual(rs.getString(1),rs.getString(3),rs.getInt(4),rs.getLong(5),null,rs.getString(6),rs.getBoolean(7)));
            },args.toArray());
        var refs=new ArrayList<Object>();
        refs.add(purchaseAccess);refs.addAll(jobs);
        db.query("""
            SELECT n.job_id,p.product_name,n.purchase_id,n.child_id,o.id,o.order_no,o.state,l.fulfilled-l.returned
            FROM erp_ops_need n JOIN erp_product p ON p.product_id=n.product_id JOIN erp_ops_job j ON j.id=n.job_id
            LEFT JOIN erp_purchase_request r ON r.id=n.purchase_id AND ?=1
            LEFT JOIN erp_trade_order o ON o.id=r.order_id AND o.kind='PURCHASE'
            LEFT JOIN erp_trade_line l ON l.order_id=o.id AND l.revision=o.revision
                AND l.product_id=n.product_id AND l.warehouse_id=j.warehouse_id
            WHERE n.job_id IN (%s) AND (n.purchase_id IS NOT NULL OR n.child_id IS NOT NULL) ORDER BY n.product_id
            """.formatted(marks),rs->{
                links.computeIfAbsent(rs.getString(1),k->new ArrayList<>()).add(new Link(rs.getString(2),
                        rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getObject(8,Long.class)));
            },refs.toArray());
    }

    private void trade(Set<String> numbers,Window window,Map<Document,Actual> facts){
        var args=new ArrayList<Object>(List.of(window.from,window.until));
        args.addAll(numbers);
        db.query("""
            SELECT o.order_no,o.kind,CONCAT(l.product_id,':',l.warehouse_id),o.id,o.state,
                COALESCE(SUM(IF(e.event_type='RETURN',-m.quantity,IF(e.id IS NULL,0,m.quantity))),0) net,
                l.price,CAST(MAX(e.created_at) AS CHAR)
            FROM erp_trade_order o JOIN erp_trade_line l ON l.order_id=o.id AND l.revision=o.revision
            LEFT JOIN erp_trade_movement m ON m.line_id=l.id
            LEFT JOIN erp_trade_entry e ON e.id=m.entry_id AND e.order_id=o.id AND e.event_type IN ('FULFILL','RETURN')
                AND e.created_at>=? AND e.created_at<?
            WHERE o.order_no IN (%s) GROUP BY o.id,l.id
            """.formatted(String.join(",",Collections.nCopies(numbers.size(),"?"))),rs->{
                long net=rs.getLong(6);
                facts.put(new Document(rs.getString(1),rs.getString(2),rs.getString(3)),
                        new Actual(rs.getString(4),rs.getString(5),null,net,
                                money(rs.getBigDecimal(7).multiply(BigDecimal.valueOf(net))),rs.getString(8),false));
            },args.toArray());
    }
}
