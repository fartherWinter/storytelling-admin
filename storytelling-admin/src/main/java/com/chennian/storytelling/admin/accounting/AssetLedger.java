package com.chennian.storytelling.admin.accounting;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import static com.chennian.storytelling.admin.accounting.BookService.*;
import static java.math.BigDecimal.ZERO;

@Service
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@Transactional
public class AssetLedger {
    private final JdbcTemplate db;
    private final BookService books;
    public record Asset(String code,String name,String department,String keeper,LocalDate date,BigDecimal amount,
                        BigDecimal residual,int months) {}
    public record Move(long assetId,String action,String department,String keeper,String note,BigDecimal proceeds) {}
    public Map<String,Object> list() {
        return Map.of("assets",db.queryForList("SELECT *,original_value-accumulated carrying FROM erp_fin_asset ORDER BY id DESC"),
                "logs",db.queryForList("SELECT * FROM erp_fin_asset_log ORDER BY id DESC LIMIT 200"));
    }
    public void acquire(Asset a,long actor) {
        String period=books.current();
        require(a.date!=null && YearMonth.from(a.date).toString().equals(period),"请按当前会计月登记购置。历史资产请在期初核实");
        require(a.months>0 && a.months<=1200 && positive(a.amount).compareTo(money(a.residual))>0,"请核对折旧月数及预计残值");
        String code=required(a.code,64);
        require(db.update("""
                INSERT IGNORE INTO erp_fin_asset(code,name,department,keeper,acquired_on,original_value,residual,months)
                VALUES(?,?,?,?,?,?,?,?)
                """,code,required(a.name,120),required(a.department,100),text(a.keeper,100),a.date,a.amount,a.residual,a.months)==1,
                "资产编号重复");
        long id=db.queryForObject("SELECT id FROM erp_fin_asset WHERE code=?",Long.class,code);
        log(id,period,"BUY","银行购置",a.amount,actor);
        books.post("ASSET:"+id,"购置 "+code,List.of(line("1601",a.amount),line("1002",a.amount.negate(),"","INVESTING")),actor);
    }
    static BigDecimal due(BigDecimal original,BigDecimal residual,BigDecimal accumulated,int months,long age) {
        if(age<=0) return ZERO;
        var depreciable=original.subtract(residual);
        var cumulative=depreciable.multiply(BigDecimal.valueOf(Math.min(age,months))).divide(BigDecimal.valueOf(months),2,RoundingMode.HALF_UP);
        return cumulative.subtract(accumulated).max(ZERO);
    }
    private BigDecimal installment(Map<String,Object> a,String period) {
        return due(decimal(a.get("original_value")),decimal(a.get("residual")),decimal(a.get("accumulated")),
                Math.toIntExact(number(a.get("months"))),ChronoUnit.MONTHS.between(YearMonth.from(LocalDate.parse(a.get("acquired_on").toString())),month(period)));
    }
    public int pending(String period) {
        return (int) db.queryForList("SELECT * FROM erp_fin_asset WHERE status='ACTIVE'").stream()
                .filter(r->installment(r,period).signum()>0).count();
    }
    public void depreciation(long actor) {
        String period=books.current();
        for(var a:db.queryForList("SELECT * FROM erp_fin_asset WHERE status='ACTIVE' ORDER BY id FOR UPDATE")) {
            BigDecimal amount=installment(a,period);
            if(amount.signum()==0) continue;
            long id=number(a.get("id"));
            db.update("UPDATE erp_fin_asset SET accumulated=accumulated+? WHERE id=?",amount,id);
            log(id,period,"DEPRECIATE","直线折旧",amount,actor);
            books.post("DEP:"+id+":"+period,"折旧 "+a.get("code"),List.of(
                    new Line("6602",amount,ZERO,"",a.get("department").toString(),"",""),line("1602",amount.negate())),actor);
        }
    }
    public void move(Move m,long actor) {
        String period=books.current();
        var rows=db.queryForList("SELECT * FROM erp_fin_asset WHERE id=? AND status='ACTIVE' FOR UPDATE",m.assetId);
        require(!rows.isEmpty(),"资产不存在或已处置");
        var a=rows.getFirst();
        BigDecimal amount=ZERO;
        String note=required(m.note,200);
        switch(required(m.action,16)) {
            case "ASSIGN","TRANSFER" -> {
                String keeper=required(m.keeper,100);
                String department="TRANSFER".equals(m.action)?required(m.department,100):a.get("department").toString();
                db.update("UPDATE erp_fin_asset SET keeper=?,department=? WHERE id=?",keeper,department,m.assetId);
                note=required(department+" · "+keeper+" · "+note,200);
            }
            case "COUNT" -> {}
            case "DISPOSE" -> {
                require(installment(a,period).signum()==0,"请先完成当月折旧");
                amount=money(m.proceeds);
                var value=decimal(a.get("original_value"));
                var accumulated=decimal(a.get("accumulated"));
                var loss=value.subtract(accumulated).subtract(amount);
                var lines=new ArrayList<Line>();
                add(lines,line("1601",value.negate()));
                add(lines,line("1602",accumulated));
                add(lines,line("1002",amount,"","INVESTING"));
                add(lines,line(loss.signum()>0?"6711":"6051",loss));
                books.post("DISPOSAL:"+m.assetId,"资产处置 "+a.get("code"),lines,actor);
                db.update("UPDATE erp_fin_asset SET status='DISPOSED' WHERE id=?",m.assetId);
            }
            default -> require(false,"未知资产操作");
        }
        log(m.assetId,period,m.action,note,amount,actor);
    }
    private void log(long id,String p,String action,String note,BigDecimal amount,long actor) {
        db.update("INSERT INTO erp_fin_asset_log(asset_id,period,action,note,amount,actor,depreciation_key) VALUES(?,?,?,?,?,?,?)",
                id,p,action,note,amount,actor,"DEPRECIATE".equals(action)?id+":"+p:null);
    }
}
