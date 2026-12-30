package com.chennian.storytelling.admin.accounting;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static com.chennian.storytelling.admin.accounting.BookService.*;

@Service
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@Transactional
public class BudgetService {
    private final JdbcTemplate db;
    public record Budget(String period,String department,String project,String account,BigDecimal amount) {}
    public record Change(long budgetId,String action,String ref,BigDecimal amount,String note) {}
    public Map<String,Object> list() {
        return Map.of("budgets",db.queryForList("SELECT *,quota-reserved-spent available FROM erp_fin_budget ORDER BY id DESC"),
                "commitments",db.queryForList("SELECT * FROM erp_fin_commitment WHERE closed=0 ORDER BY ref"),
                "logs",db.queryForList("SELECT * FROM erp_fin_budget_log ORDER BY id DESC LIMIT 200"));
    }
    public void create(Budget input,long actor) {
        String period=required(input.period,7);
        require(period.matches("[0-9]{4}") || month(period)!=null,"请填写年度或月度");
        String department=required(input.department,100),project=text(input.project,100),account=required(input.account,20);
        require(db.queryForObject("SELECT COUNT(*) FROM erp_fin_account WHERE code=?",Integer.class,account)==1,"科目不存在");
        require(db.update("""
                INSERT IGNORE INTO erp_fin_budget(period,department,project,account,quota) VALUES(?,?,?,?,?)
                """,period,department,project,account,positive(input.amount))==1,"同一维度预算已存在，请调整额度");
        long id=db.queryForObject("SELECT id FROM erp_fin_budget WHERE period=? AND department=? AND project=? AND account=?",
                Long.class,period,department,project,account);
        log(id,"","CREATE",input.amount,actor,"编制预算");
    }
    private void log(long id,String ref,String action,BigDecimal amount,long actor,String note) {
        db.update("INSERT INTO erp_fin_budget_log(budget_id,ref,action,amount,actor,note) VALUES(?,?,?,?,?,?)",
                id,ref,action,amount,actor,note);
    }
    static BigDecimal left(BigDecimal quota,BigDecimal reserved,BigDecimal spent) {
        var left=quota.subtract(reserved).subtract(spent);
        require(left.signum()>=0,"预算额度不足");
        return left;
    }
    private Map<String,Object> budget(long id) {
        var rows=db.queryForList("SELECT * FROM erp_fin_budget WHERE id=? FOR UPDATE",id);
        require(!rows.isEmpty(),"找不到预算");
        return rows.getFirst();
    }
    public void change(Change input,long actor) {
        require(!text(input.ref,100).toUpperCase(java.util.Locale.ROOT).startsWith("OPS:"),"关联报销的占用请通过原单处理");
        switch(required(input.action,16)) {
            case "RESERVE" -> reserve(input.ref,input.budgetId,input.amount,actor);
            case "EXECUTE" -> execute(input.ref,input.amount,actor);
            case "RELEASE" -> release(input.ref,actor);
            case "ADJUST" -> {
                var r=budget(input.budgetId);
                require(input.amount!=null,"请填写调整金额");
                positive(input.amount.abs());
                left(decimal(r.get("quota")).add(input.amount),decimal(r.get("reserved")),decimal(r.get("spent")));
                db.update("UPDATE erp_fin_budget SET quota=quota+? WHERE id=?",input.amount,input.budgetId);
                log(input.budgetId,"","ADJUST",input.amount,actor,required(input.note,200));
            }
            default -> require(false,"预算操作不支持");
        }
    }
    public void reserve(String ref,long budgetId,BigDecimal amount,long actor) {
        var b=budget(budgetId);
        var period=db.queryForObject("SELECT COALESCE(period,DATE_FORMAT(CURRENT_DATE,'%Y-%m')) FROM erp_fin_book WHERE id=1",String.class);
        require(period.startsWith(b.get("period").toString()),"预算与当前期间不符");
        require(required(ref,100).equals(ref),"请核对占用单号");
        left(decimal(b.get("quota")),decimal(b.get("reserved")).add(positive(amount)),decimal(b.get("spent")));
        require(db.update("INSERT IGNORE INTO erp_fin_commitment(ref,budget_id,amount) VALUES(?,?,?)",ref,budgetId,amount)==1,"占用单号已存在");
        db.update("UPDATE erp_fin_budget SET reserved=reserved+? WHERE id=?",amount,budgetId);
        log(budgetId,ref,"RESERVE",amount,actor,"申请占用");
    }
    private Map<String,Object> commitment(String ref) {
        List<Map<String,Object>> rows=db.queryForList("SELECT * FROM erp_fin_commitment WHERE ref=? AND closed=0 FOR UPDATE",required(ref,100));
        require(!rows.isEmpty(),"占用单不存在或已关闭");
        return rows.getFirst();
    }
    public void execute(String ref,BigDecimal amount,long actor) {
        var c=commitment(ref);
        var id=number(c.get("budget_id"));
        var left=decimal(c.get("amount")).subtract(decimal(c.get("spent"))).subtract(positive(amount));
        require(left.signum()>=0,"执行金额超过剩余占用");
        db.update("UPDATE erp_fin_budget SET reserved=reserved-?,spent=spent+? WHERE id=?",amount,amount,id);
        db.update("UPDATE erp_fin_commitment SET spent=spent+?,closed=? WHERE ref=?",amount,left.signum()==0,ref);
        log(id,ref,"EXECUTE",amount,actor,"占用转执行");
    }
    public void release(String ref,long actor) {
        var c=commitment(ref);
        long id=number(c.get("budget_id"));
        var left=decimal(c.get("amount")).subtract(decimal(c.get("spent")));
        db.update("UPDATE erp_fin_budget SET reserved=reserved-? WHERE id=?",left,id);
        db.update("UPDATE erp_fin_commitment SET closed=1 WHERE ref=?",ref);
        log(id,ref,"RELEASE",left,actor,"释放未执行额");
    }
}
