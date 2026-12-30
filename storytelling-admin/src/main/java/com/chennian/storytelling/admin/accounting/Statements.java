package com.chennian.storytelling.admin.accounting;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import static com.chennian.storytelling.admin.accounting.BookService.*;
import static java.math.BigDecimal.ZERO;

/** All statements, drills and close checks derive from posted lines, never from today's order balances. */
@Service
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@Transactional
public class Statements {
    private final JdbcTemplate db;
    private final BookService books;
    private final AssetLedger assets;

    public List<Map<String,Object>> vouchers(String period) {
        return db.queryForList("""
                SELECT v.*,u.nick_name maker,r.nick_name checker,
                    (SELECT SUM(debit) FROM erp_fin_line l WHERE l.voucher_id=v.id) amount
                FROM erp_fin_voucher v LEFT JOIN sys_user u ON u.user_id=v.actor LEFT JOIN sys_user r ON r.user_id=v.reviewer
                WHERE v.period=? ORDER BY v.id DESC
                """,period);
    }
    public List<Map<String,Object>> lines(String period,Long voucherId,String account) {
        return db.queryForList("""
                SELECT l.*,a.name,v.memo,v.source,v.period,v.status FROM erp_fin_line l
                JOIN erp_fin_voucher v ON v.id=l.voucher_id JOIN erp_fin_account a ON a.code=l.account
                WHERE v.period=? AND (? IS NULL OR v.id=?) AND (? IS NULL OR l.account=?)
                AND (? IS NOT NULL OR v.status='POSTED') ORDER BY l.id
                """,period,voucherId,voucherId,account,account,voucherId);
    }
    public List<Map<String,Object>> trial(String period) {
        return db.queryForList("""
                SELECT a.code,a.name,a.category,COALESCE(t.opening,0) opening,COALESCE(t.debit,0) debit,
                    COALESCE(t.credit,0) credit,COALESCE(t.balance,0) balance,COALESCE(t.activity,0) activity
                FROM erp_fin_account a LEFT JOIN (
                    SELECT l.account,SUM(IF(v.period<? OR v.source='OPEN',l.debit-l.credit,0)) opening,
                        SUM(IF(v.period=? AND v.source<>'OPEN',l.debit,0)) debit,
                        SUM(IF(v.period=? AND v.source<>'OPEN',l.credit,0)) credit,
                        SUM(l.debit-l.credit) balance,
                        SUM(IF(v.period=? AND v.source NOT LIKE 'CLOSE:%' AND v.source<>'OPEN',l.debit-l.credit,0)) activity
                    FROM erp_fin_line l JOIN erp_fin_voucher v ON v.id=l.voucher_id
                    WHERE v.status='POSTED' AND v.period<=? GROUP BY l.account
                ) t ON t.account=a.code ORDER BY a.code
                """,period,period,period,period,period);
    }
    public Map<String,Object> report(String period) {
        var trial=trial(period);
        Map<String,BigDecimal> totals=totals(trial);
        var flows=db.queryForList("""
                SELECT l.cash_flow category,SUM(l.debit) inflow,SUM(l.credit) outflow,SUM(l.debit-l.credit) net
                FROM erp_fin_line l JOIN erp_fin_voucher v ON v.id=l.voucher_id
                WHERE v.status='POSTED' AND v.period=? AND v.source<>'OPEN'
                AND l.cash_flow IN ('OPERATING','INVESTING','FINANCING') GROUP BY l.cash_flow
                """,period);
        totals.put("cashChange",flows.stream().map(r->decimal(r.get("net"))).reduce(ZERO,BigDecimal::add));
        return Map.of("trial",trial,"totals",totals,"flows",flows);
    }
    static Map<String,BigDecimal> totals(List<Map<String,Object>> trial) {
        var t=new LinkedHashMap<String,BigDecimal>();
        for(String k:List.of("assets","liabilities","equity","income","expenses","debit","credit","openingCash","cash","gross")) t.put(k,ZERO);
        for(var row:trial) {
            var closing=decimal(row.get("balance"));
            var activity=decimal(row.get("activity"));
            var category=row.get("category").toString();
            t.merge("debit",decimal(row.get("debit")),BigDecimal::add);
            t.merge("credit",decimal(row.get("credit")),BigDecimal::add);
            if(Set.of("6001","6401").contains(row.get("code"))) t.merge("gross",activity.negate(),BigDecimal::add);
            if(category.equals("CASH")) {
                t.merge("openingCash",decimal(row.get("opening")),BigDecimal::add);
                t.merge("cash",closing,BigDecimal::add);
            }
            switch(category) {
                case "CASH","ASSET" -> t.merge("assets",closing,BigDecimal::add);
                case "LIABILITY" -> t.merge("liabilities",closing.negate(),BigDecimal::add);
                case "EQUITY" -> t.merge("equity",closing.negate(),BigDecimal::add);
                case "INCOME","EXPENSE" -> {
                    // Before closing, untransferred net profit is already part of equity.
                    t.merge("equity",closing.negate(),BigDecimal::add);
                    if(category.equals("INCOME")) t.merge("income",activity.negate(),BigDecimal::add);
                    else t.merge("expenses",activity,BigDecimal::add);
                }
            }
        }
        t.put("profit",t.get("income").subtract(t.get("expenses")));
        return t;
    }
    private int count(String sql,Object... args) {return db.queryForObject(sql,Integer.class,args);}
    public Map<String,Object> checks(String period) {
        var pending=new LinkedHashMap<String,Object>();
        pending.put("待审核或过账凭证",count("SELECT COUNT(*) FROM erp_fin_voucher WHERE period=? AND status IN ('DRAFT','APPROVED')",period));
        pending.put("待计提资产",assets.pending(period));
        pending.put("待计提工时",count("SELECT COUNT(*) "+TradePosting.LABOR));
        pending.put("待结清工单",count("SELECT COUNT(*) "+TradePosting.COMPLETED));
        pending.put("待匹配银行流水",count("SELECT COUNT(*) FROM erp_fin_bank WHERE line_id IS NULL AND DATE_FORMAT(booked_on,'%Y-%m')<=?",period));
        pending.put("待同步库存流水",count("""
                SELECT COUNT(*) FROM erp_inventory_log l LEFT JOIN erp_fin_source s ON s.source=CONCAT('I:',l.id) WHERE s.source IS NULL
                """));
        pending.put("待同步原单收付",count("""
                SELECT COUNT(*) FROM erp_trade_entry e LEFT JOIN erp_fin_source s ON s.source=CONCAT('T:',e.id)
                WHERE e.event_type IN ('SETTLE','REFUND') AND s.source IS NULL
                """));
        pending.put("超额开票订单",count("""
                SELECT COUNT(*) FROM erp_trade_order o WHERE o.posted<(SELECT SUM(gross) FROM erp_fin_invoice f WHERE f.order_id=o.id)
                """));
        var totals=totals(trial(period));
        pending.put("试算不平",totals.get("debit").compareTo(totals.get("credit"))==0 &&
                totals.get("assets").compareTo(totals.get("liabilities").add(totals.get("equity")))==0?0:1);
        return pending;
    }
    public void close(String period,long actor) {
        require(books.current().equals(period),"请刷新当前期间");
        var checks=checks(period);
        checks.forEach((k,v)->require(number(v)==0,"无法结账："+k));
        List<Line> lines=new ArrayList<>();
        BigDecimal net=ZERO;
        for(var row:db.queryForList("""
                SELECT l.account,l.auxiliary,l.department,l.project,SUM(l.debit-l.credit) amount
                FROM erp_fin_line l JOIN erp_fin_account a ON a.code=l.account JOIN erp_fin_voucher v ON v.id=l.voucher_id
                WHERE v.period=? AND v.status='POSTED' AND a.category IN ('INCOME','EXPENSE')
                GROUP BY l.account,l.auxiliary,l.department,l.project
                """,period)) {
            var amount=decimal(row.get("amount"));
            net=net.add(amount);
            add(lines,new Line(row.get("account").toString(),amount.negate().max(ZERO),amount.max(ZERO),
                    row.get("auxiliary").toString(),row.get("department").toString(),row.get("project").toString(),""));
        }
        add(lines,line("4104",net));
        books.post("CLOSE:"+period,"月末损益结转",lines,actor);
        String next=month(period).plusMonths(1).toString();
        db.update("UPDATE erp_fin_period SET closed_at=NOW(3),closed_by=? WHERE period=?",actor,period);
        db.update("INSERT INTO erp_fin_period(period) VALUES(?)",next);
        db.update("UPDATE erp_fin_book SET period=? WHERE id=1",next);
    }
}
