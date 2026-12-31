package com.chennian.storytelling.admin.accounting;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import static java.math.BigDecimal.ZERO;
import static com.chennian.storytelling.admin.accounting.BookService.require;

@Service
@Profile({"acceptance","business"})
@RequiredArgsConstructor
public class Reconciliation {
    private final JdbcTemplate db;
    public record CashReview(BigDecimal actual,BigDecimal difference) {}
    public BigDecimal cashBalance(){
        return db.queryForObject("""
            SELECT IF((SELECT opened_at FROM erp_fin_book WHERE id=1) IS NULL,NULL,COALESCE(SUM(l.debit-l.credit),0))
            FROM erp_fin_line l JOIN erp_fin_voucher v ON v.id=l.voucher_id JOIN erp_fin_account a ON a.code=l.account
            WHERE v.status='POSTED' AND a.category='CASH'
            """,BigDecimal.class);
    }
    public CashReview cashReview(BigDecimal opening,BigDecimal expected,LocalDateTime from,LocalDateTime until){
        var actual=opening.add(db.queryForObject("""
            SELECT COALESCE(SUM(l.debit-l.credit),0) FROM erp_fin_line l JOIN erp_fin_voucher v ON v.id=l.voucher_id
            JOIN erp_fin_account a ON a.code=l.account WHERE v.status='POSTED' AND a.category='CASH'
            AND v.posted_at>=? AND v.posted_at<?
            """,BigDecimal.class,from,until));
        return new CashReview(actual,actual.subtract(expected));
    }
    public record Row(String entry,String event,String document,String original,String source,String cashId,
                      int quantity,BigDecimal amount,BigDecimal cost,String period,Long voucher,Long cashVoucher,
                      BigDecimal debit,BigDecimal credit,BigDecimal difference,String state) {}
    public record Trace(String number,String kind,String state,BigDecimal fulfilled,BigDecimal settled,
                        BigDecimal balance,BigDecimal fulfillmentDifference,BigDecimal settlementDifference,
                        BigDecimal difference,List<Row> rows) {}

    public List<Map<String,Object>> pending(){
        return db.queryForList("""
            SELECT '库存' kind,i.document_number document,o.id orderId,o.order_no orderNo,i.change_quantity quantity,NULL amount
            FROM erp_inventory_log i LEFT JOIN erp_fin_source s ON s.source=CONCAT('I:',i.id)
            LEFT JOIN erp_trade_movement m ON m.business_no=i.document_number
            LEFT JOIN erp_trade_entry e ON e.id=m.entry_id LEFT JOIN erp_trade_order o ON o.id=e.order_id WHERE s.source IS NULL
            UNION ALL
            SELECT '收付',e.id,o.id,o.order_no,NULL,IF(e.event_type='REFUND',-e.amount,e.amount)
            FROM erp_trade_entry e JOIN erp_trade_order o ON o.id=e.order_id
            LEFT JOIN erp_fin_source s ON s.source=CONCAT('T:',e.id)
            WHERE e.event_type IN ('SETTLE','REFUND') AND s.source IS NULL
            ORDER BY kind,orderNo,document
            """);
    }

    // 一次核销可分给多单。取资金单整组分摊的已过账金额，不能把整张凭证算给其中一单。
    private static final String ENTRIES="""
        WITH facts AS (
          SELECT e.id,e.created_at,e.event_type,m.business_no,m.original_no,a.cash_id,
            IF(e.event_type IN ('FULFILL','RETURN'),CONCAT('I:',i.id),CONCAT('T:',e.id)) source,
            IF(e.event_type IN ('RETURN','SETTLE'),-1,1)*COALESCE(m.quantity*l.price,e.amount) expected,
            IF(e.event_type IN ('FULFILL','RETURN'),IF(o.kind='PURCHASE',1,-1)*IF(e.event_type='RETURN',-1,1)*m.quantity,0) qty,
            i.change_quantity,c.cost,c.quantity cost_qty
          FROM erp_trade_entry e JOIN erp_trade_order o ON o.id=e.order_id
          LEFT JOIN erp_trade_movement m ON m.entry_id=e.id LEFT JOIN erp_trade_line l ON l.id=m.line_id
          LEFT JOIN erp_inventory_log i ON i.document_number=m.business_no AND i.product_id=l.product_id AND i.warehouse_id=l.warehouse_id
          LEFT JOIN erp_fin_cost c ON c.log_id=i.id LEFT JOIN erp_fin_allocation a ON a.entry_id=e.id
          WHERE e.order_id=?
        ), applied AS (
          SELECT a.cash_id,SUM(a.amount) total FROM erp_fin_allocation a
          WHERE a.cash_id IN (SELECT cash_id FROM facts) GROUP BY a.cash_id
        ), journals AS (
          SELECT v.source,v.id,v.period,SUM(l.debit) debit,SUM(l.credit) credit,
            SUM(CASE l.account WHEN '1122' THEN l.debit-l.credit WHEN '2202' THEN l.credit-l.debit ELSE 0 END) posted
          FROM erp_fin_voucher v JOIN erp_fin_line l ON l.voucher_id=v.id
          WHERE v.status='POSTED' AND v.source IN (SELECT source FROM facts) GROUP BY v.id
        ), splits AS (
          SELECT a.cash_id,COUNT(DISTINCT v.id) batches,MIN(v.id) voucher,
            SUM(CASE l.account WHEN '1122' THEN l.debit-l.credit WHEN '2202' THEN l.credit-l.debit ELSE 0 END) posted,
            SUM(l.debit) debit,SUM(l.credit) credit
          FROM applied a JOIN erp_fin_voucher v ON v.source LIKE 'APPLY:%' AND v.status='POSTED'
          JOIN erp_fin_request r ON v.source=CONCAT('APPLY:',r.id)
            AND (r.id=a.cash_id OR JSON_UNQUOTE(JSON_EXTRACT(r.payload,'$.cashId'))=a.cash_id)
          JOIN erp_fin_line l ON l.voucher_id=v.id GROUP BY a.cash_id
        )
        SELECT f.*,s.opening,s.period,IF(f.cash_id IS NULL,j.id,IF(x.batches=1,x.voucher,NULL)) voucher,
          cv.id cashVoucher,COALESCE(j.debit,x.debit) debit,COALESCE(j.credit,x.credit) credit,
          IF(f.cash_id IS NULL,j.posted-f.expected,x.posted+a.total) difference
        FROM facts f LEFT JOIN erp_fin_source s ON s.source=f.source
        LEFT JOIN journals j ON j.source=f.source LEFT JOIN applied a ON a.cash_id=f.cash_id
        LEFT JOIN splits x ON x.cash_id=f.cash_id
        LEFT JOIN erp_fin_voucher cv ON cv.source=CONCAT('CASH:',f.cash_id) AND cv.status='POSTED'
        ORDER BY f.created_at,f.id,f.business_no
        """;

    public Trace trace(String id) {
        var orders=db.queryForList("""
            SELECT o.order_no,o.kind,o.posted,o.settled,b.opened_at
            FROM erp_trade_order o JOIN erp_fin_book b ON b.id=1 WHERE o.id=?
            """,id);
        require(!orders.isEmpty(),"找不到原单");
        var order=orders.getFirst();
        boolean opened=order.get("opened_at")!=null;
        var rows=db.query(ENTRIES,(rs,n)->{
            BigDecimal debit=rs.getBigDecimal("debit"),credit=rs.getBigDecimal("credit"),diff=rs.getBigDecimal("difference");
            int qty=rs.getInt("qty");
            String cash=rs.getString("cash_id");
            String state;
            if(!opened)state="未开账";
            else if(rs.getString("source")==null)state="确有差异";
            else if(rs.getString("period")==null)state="待同步";
            else if(rs.getBoolean("opening"))state="已纳入期初";
            else if(diff==null || diff.signum()!=0 || debit.compareTo(credit)!=0
                    || (cash!=null&&rs.getObject("cashVoucher")==null)
                    || (qty!=0&&(qty!=rs.getInt("change_quantity")||qty!=rs.getInt("cost_qty"))))state="确有差异";
            else state="已入账";
            return new Row(rs.getString("id"),rs.getString("event_type"),rs.getString("business_no"),
                    rs.getString("original_no"),rs.getString("source"),cash,qty,rs.getBigDecimal("expected"),
                    rs.getBigDecimal("cost"),rs.getString("period"),rs.getObject("voucher",Long.class),
                    rs.getObject("cashVoucher",Long.class),debit,credit,diff,state);
        },id);
        BigDecimal fulfilled=ZERO,settled=ZERO,difference=ZERO;
        var batches=new HashSet<String>();
        boolean pending=false,mismatch=false,missing=false,compared=false;
        for(var r:rows){
            if(Set.of("FULFILL","RETURN").contains(r.event))fulfilled=fulfilled.add(r.amount);
            else settled=settled.subtract(r.amount);
            pending|="待同步".equals(r.state);
            mismatch|="确有差异".equals(r.state);
            if("已纳入期初".equals(r.state))continue;
            if(r.difference==null)missing=true;
            else if(r.cashId==null||batches.add(r.cashId)){
                difference=difference.add(r.difference);
                compared=true;
            }
        }
        var posted=(BigDecimal)order.get("posted");
        var paid=(BigDecimal)order.get("settled");
        var fulfillmentDifference=posted.subtract(fulfilled);
        var settlementDifference=paid.subtract(settled);
        mismatch|=fulfillmentDifference.signum()!=0||settlementDifference.signum()!=0;
        String state=!opened?"未开账":mismatch?"确有差异":pending?"待同步":rows.isEmpty()?"暂无收发":"已入账";
        return new Trace((String)order.get("order_no"),(String)order.get("kind"),state,fulfilled,settled,
                posted.subtract(paid),fulfillmentDifference,settlementDifference,opened&&!missing&&compared?difference:null,rows);
    }
}
