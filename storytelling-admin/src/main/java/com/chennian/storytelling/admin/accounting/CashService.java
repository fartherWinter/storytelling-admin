package com.chennian.storytelling.admin.accounting;

import com.chennian.storytelling.admin.trade.TradeLedger;
import com.chennian.storytelling.admin.trade.TradeOrders;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import static com.chennian.storytelling.admin.accounting.BookService.*;
import static java.math.BigDecimal.ZERO;

@Service
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@Transactional
public class CashService {
    private final JdbcTemplate db;
    private final BookService books;
    private final TradeLedger trade;
    private final TradeOrders orders;
    public record Split(String orderId,BigDecimal amount) {}
    public record Payment(String kind,String account,String target,long partnerId,BigDecimal amount,String note,List<Split> splits) {}
    public record Apply(String cashId,List<Split> splits) {}
    public record BankRow(String reference,String account,LocalDate date,BigDecimal amount,String note) {}
    public record Match(String reference,long lineId) {}
    public record Bill(String number,String orderId,String original,BigDecimal gross,BigDecimal rate) {}
    public Map<String,Object> cash() {
        return Map.of("funds",db.queryForList("""
                SELECT a.code,a.name,SUM(IF(v.status='POSTED',l.debit-l.credit,0)) balance FROM erp_fin_account a
                LEFT JOIN erp_fin_line l ON a.code=l.account LEFT JOIN erp_fin_voucher v ON v.id=l.voucher_id
                WHERE a.category='CASH' GROUP BY a.code,a.name ORDER BY a.code
                """),"orders",books.openItems(false),"partners",db.queryForList("""
                SELECT 'SALE' kind,customer_id id,customer_name name FROM erp_customer WHERE status=1
                UNION ALL SELECT 'PURCHASE',supplier_id,supplier_name FROM erp_supplier WHERE status<>'inactive' ORDER BY name
                """),"payments",db.queryForList("SELECT * FROM erp_fin_cash ORDER BY created_at DESC"),
                "allocations",db.queryForList("SELECT * FROM erp_fin_allocation ORDER BY cash_id,order_no"));
    }
    private void cashAccount(String code) {require(books.category(code).equals("CASH"),"请选资金账户");}
    public void pay(UUID id,Payment input,long actor,String user) {
        String period=books.current(),memo=required(input.note,200),kind=required(input.kind,12);
        cashAccount(input.account);
        BigDecimal amount=positive(input.amount);
        boolean transfer="TRANSFER".equals(kind),sale="SALE".equals(kind);
        String partner=null;
        if(transfer) {
            cashAccount(input.target);
            require(!input.account.equals(input.target),"调出调入账户不能相同");
            books.post("TRANSFER:"+id,memo,List.of(line(input.account,amount.negate(),"","INTERNAL"),
                    line(input.target,amount,"","INTERNAL")),actor);
        } else {
            require(sale || "PURCHASE".equals(kind),"请选择收款、付款或转账");
            var names=db.queryForList(sale?"SELECT customer_name FROM erp_customer WHERE customer_id=? AND status=1"
                    :"SELECT supplier_name FROM erp_supplier WHERE supplier_id=? AND status<>'inactive'",String.class,input.partnerId);
            require(!names.isEmpty(),"往来单位无效");
            partner=names.getFirst();
            var signed=sale?amount:amount.negate();
            books.post("CASH:"+id,memo,List.of(line(input.account,signed,"","OPERATING"),
                    line(sale?"2203":"1123",signed.negate(),kind+":"+input.partnerId,"")),actor);
        }
        db.update("""
                INSERT INTO erp_fin_cash(id,period,account,target,kind,partner_id,partner,amount,unapplied,note,actor)
                VALUES(?,?,?,?,?,?,?,?,?,?,?)
                """,id.toString(),period,input.account,transfer?input.target:null,kind,transfer?null:input.partnerId,partner,amount,
                transfer?ZERO:amount,memo,actor);
        if(!transfer && input.splits!=null && !input.splits.isEmpty()) apply(id,new Apply(id.toString(),input.splits),actor,user);
    }
    static BigDecimal remainder(BigDecimal before,List<Split> splits) {
        require(splits!=null && !splits.isEmpty() && splits.size()<=100,"请指定 1 至 100 张核销单");
        Set<String> seen=new HashSet<>();
        for(var s:splits) {
            require(s!=null && seen.add(required(s.orderId,36)),"订单重复");
            before=before.subtract(positive(s.amount));
        }
        require(before.signum()>=0,"分摊金额超过可用预收付");
        return before;
    }
    public void apply(UUID id,Apply input,long actor,String user) {
        String period=books.current();
        var rows=db.queryForList("SELECT * FROM erp_fin_cash WHERE id=? FOR UPDATE",input.cashId);
        require(!rows.isEmpty(),"找不到资金单");
        var row=rows.getFirst();
        String kind=row.get("kind").toString();
        boolean sale="SALE".equals(kind);
        BigDecimal before=decimal(row.get("unapplied")),after=remainder(before,input.splits);
        for(var s:input.splits.stream().sorted(Comparator.comparing(Split::orderId)).toList()) {
            var order=orders.order(s.orderId,TradeOrders.Kind.valueOf(kind),true);
            require(order.partnerId()==number(row.get("partner_id")),"只能核销相同往来单位的订单");
            UUID entry=UUID.randomUUID();
            trade.pay(s.orderId,new TradeLedger.Payment(entry,s.amount,false,"资金分摊 "+input.cashId),actor,user);
            db.update("INSERT INTO erp_fin_allocation VALUES(?,?,?,?,?,?)",entry.toString(),input.cashId,s.orderId,order.orderNo(),s.amount,actor);
            db.update("INSERT INTO erp_fin_source(source,period) VALUES(?,?)","T:"+entry,period);
        }
        db.update("UPDATE erp_fin_cash SET unapplied=? WHERE id=?",after,input.cashId);
        var signed=sale?before.subtract(after):after.subtract(before);
        String aux=kind+":"+row.get("partner_id");
        books.post("APPLY:"+id,"预收付分摊 "+input.cashId,List.of(line(sale?"2203":"1123",signed,aux,""),
                line(sale?"1122":"2202",signed.negate(),aux,"")),actor);
    }
    public Map<String,Object> bank() {
        return Map.of("bank",db.queryForList("SELECT * FROM erp_fin_bank ORDER BY booked_on DESC,reference_no"),
                "lines",db.queryForList("""
                    SELECT l.id,l.account,l.debit-l.credit amount,v.period,v.memo,v.id voucherId
                    FROM erp_fin_line l JOIN erp_fin_voucher v ON v.id=l.voucher_id
                    JOIN erp_fin_account a ON a.code=l.account LEFT JOIN erp_fin_bank b ON b.line_id=l.id
                    WHERE a.category='CASH' AND b.line_id IS NULL AND v.status='POSTED' AND v.source<>'OPEN'
                    ORDER BY l.id DESC
                    """));
    }
    public void importBank(List<BankRow> rows) {
        books.current();
        require(rows!=null && !rows.isEmpty() && rows.size()<=500,"单次导入 1 至 500 行");
        for(var r:rows) {
            require(r!=null && r.date!=null && r.amount!=null,"请核对流水日期与金额");
            positive(r.amount.abs());
            cashAccount(r.account);
            require(db.update("""
                    INSERT IGNORE INTO erp_fin_bank(reference_no,booked_on,account,amount,note) VALUES(?,?,?,?,?)
                    """,required(r.reference,80),r.date,r.account,r.amount,text(r.note,200))==1,"重复流水号："+r.reference);
        }
    }
    public void match(Match match,long actor) {
        books.current();
        require(db.update("""
                UPDATE erp_fin_bank b JOIN erp_fin_line l ON l.id=? JOIN erp_fin_voucher v ON v.id=l.voucher_id
                LEFT JOIN erp_fin_bank existing ON existing.line_id=l.id
                SET b.line_id=l.id,b.matched_by=? WHERE b.reference_no=? AND b.line_id IS NULL AND existing.line_id IS NULL
                AND v.status='POSTED' AND v.source<>'OPEN' AND b.account=l.account AND b.amount=l.debit-l.credit
                """,match.lineId,actor,match.reference)==1,"未找到同账户、同金额且方向相符的未核对分录");
    }
    public Map<String,Object> invoices() {
        return Map.of("orders",db.queryForList("""
                SELECT o.id,o.order_no orderNo,o.partner_name partner,o.kind,o.posted,
                o.posted-COALESCE((SELECT SUM(gross) FROM erp_fin_invoice i WHERE i.order_id=o.id),0) unbilled
                FROM erp_trade_order o WHERE o.posted>0 ORDER BY o.created_at DESC
                """),"bills",db.queryForList("""
                SELECT i.*,i.gross+COALESCE((SELECT SUM(gross) FROM erp_fin_invoice r WHERE r.original_no=i.number),0) reversible
                FROM erp_fin_invoice i ORDER BY period DESC,number DESC
                """));
    }
    static BigDecimal tax(BigDecimal gross,BigDecimal rate) {
        require(rate!=null && rate.signum()>=0 && rate.scale()<=3 && rate.compareTo(BigDecimal.valueOf(100))<=0,"税率应为 0 至 100");
        return positive(gross).multiply(rate).divide(BigDecimal.valueOf(100).add(rate),2,RoundingMode.HALF_UP);
    }
    public void bill(Bill input,long actor) {
        String period=books.current(),number=required(input.number,64),original=text(input.original,64);
        BigDecimal gross=positive(input.gross),rate=input.rate,tax;
        String orderId=input.orderId;
        if(!original.isEmpty()) {
            var rows=db.queryForList("SELECT * FROM erp_fin_invoice WHERE number=? AND original_no IS NULL FOR UPDATE",original);
            require(!rows.isEmpty(),"请选择原始发票");
            var r=rows.getFirst();
            orderId=r.get("order_id").toString();
            var prior=db.queryForMap("SELECT COALESCE(SUM(gross),0) gross,COALESCE(SUM(tax),0) tax FROM erp_fin_invoice WHERE original_no=?",original);
            BigDecimal remaining=decimal(r.get("gross")).add(decimal(prior.get("gross")));
            require(gross.compareTo(remaining)<=0,"红冲超过原票剩余额度");
            rate=decimal(r.get("rate"));
            BigDecimal leftTax=decimal(r.get("tax")).add(decimal(prior.get("tax")));
            tax=(gross.compareTo(remaining)==0?leftTax:tax(gross,rate).min(leftTax)).negate();
            gross=gross.negate();
        } else tax=tax(gross,rate);
        var o=orders.order(orderId,null,true);
        if(original.isEmpty()) {
            BigDecimal billed=db.queryForObject("SELECT COALESCE(SUM(gross),0) FROM erp_fin_invoice WHERE order_id=?",BigDecimal.class,orderId);
            require(billed.add(gross).compareTo(o.posted())<=0,"开票超过净履约金额");
        }
        require(db.update("""
                INSERT IGNORE INTO erp_fin_invoice(number,period,order_id,order_no,kind,gross,tax,rate,original_no,actor)
                VALUES(?,?,?,?,?,?,?,?,?,?)
                """,number,period,orderId,o.orderNo(),o.kind().name(),gross,tax,rate,original.isEmpty()?null:original,actor)==1,"发票号已存在");
        if(tax.signum()!=0) {
            boolean sale=o.kind()==TradeOrders.Kind.SALE;
            var signed=sale?tax:tax.negate();
            books.post("BILL:"+number,"价税分离 "+o.orderNo(),List.of(line(sale?"6001":"6401",signed),
                    line("2221",signed.negate(),sale?"销项":"进项","")),actor);
        }
    }
}
