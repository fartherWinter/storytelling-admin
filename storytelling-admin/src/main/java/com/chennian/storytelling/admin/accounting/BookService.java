package com.chennian.storytelling.admin.accounting;

import com.chennian.storytelling.common.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

import static java.math.BigDecimal.ZERO;

/** A book lock serializes the opening snapshot, source claims and month-end cut. */
@Service
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@Transactional
public class BookService {
    private final JdbcTemplate db;
    public record Account(String code,String name,String category,String auxiliary) {}
    public record Center(String name,String department) {}
    public record StockKey(long productId,long warehouseId,int quantity,BigDecimal unitCost) {}
    public record Opening(String name,String period,BigDecimal cash,BigDecimal bank,BigDecimal capital,
                          List<StockKey> positions,List<Line> other) {}
    public record Line(String account,BigDecimal debit,BigDecimal credit,String auxiliary,String department,
                       String project,String flow) {
        Line opposite() {return new Line(account,credit,debit,auxiliary,department,project,flow);}
    }
    public record Manual(String memo,List<Line> lines) {}
    public record Action(long voucherId,String action,String reason) {}

    static void require(boolean ok,String text) {
        if(!ok) throw new ServiceException(text);
    }
    static String text(String input,int size) {
        String v=Objects.toString(input,"").strip();
        require(v.length()<=size,"文本过长");
        return v;
    }
    static String required(String input,int size) {
        String value=text(input,size);
        require(!value.isEmpty(),"请填写必填项");
        return value;
    }
    static BigDecimal money(BigDecimal v) {
        require(v!=null && v.signum()>=0 && v.scale()<=2 && v.precision()-v.scale()<=18,"金额必须非负且最多两位小数");
        return v;
    }
    static BigDecimal positive(BigDecimal v) {
        require(money(v).signum()>0,"金额须大于零");
        return v;
    }
    static BigDecimal decimal(Object v) {return new BigDecimal(v.toString());}
    static long number(Object v) {return ((Number)v).longValue();}
    static BigDecimal cents(BigDecimal amount) {return amount.setScale(2,RoundingMode.HALF_UP);}
    static YearMonth month(String period) {
        try {return YearMonth.parse(period);}
        catch(RuntimeException ex) {throw new ServiceException("会计期间应为年-月");}
    }
    static Line line(String account, BigDecimal signed, String aux,String flow) {
        return new Line(account,signed.max(ZERO),signed.negate().max(ZERO),aux,"","",flow);
    }
    static Line line(String account,BigDecimal signed) {return line(account,signed,"","");}
    static void add(List<Line> lines,Line l) {
        if(l.debit.signum()!=0 || l.credit.signum()!=0) lines.add(l);
    }
    public String lock() {
        return db.queryForObject("SELECT period FROM erp_fin_book WHERE id=1 FOR UPDATE",String.class);
    }
    public String current() {
        String p=lock();
        require(p!=null,"请由财务主管先启用账套");
        return p;
    }
    public Map<String,Object> settings() {
        return Map.of("book",db.queryForMap("SELECT name,currency,period,CURRENT_DATE today,opened_at openedAt FROM erp_fin_book WHERE id=1"),
                "accounts",db.queryForList("SELECT * FROM erp_fin_account ORDER BY code"),
                "periods",db.queryForList("SELECT * FROM erp_fin_period ORDER BY period DESC"),
                "centers",db.queryForList("SELECT * FROM erp_fin_center ORDER BY id"));
    }
    public void account(Account a) {
        require(required(a.code,20).matches("[0-9]{4,20}") && Set.of("ASSET","CASH","LIABILITY","EQUITY","INCOME","EXPENSE")
                .contains(required(a.category,12)) && Set.of("NONE","CUSTOMER","SUPPLIER","WAREHOUSE","CENTER","PROJECT","DEPARTMENT")
                .contains(required(a.auxiliary,20)),"请核对科目编号、类别和辅助核算");
        require(!a.category.equals("CASH") || a.auxiliary.equals("NONE"),"资金账户不支持辅助核算");
        require(db.update("INSERT IGNORE INTO erp_fin_account(code,name,category,auxiliary) VALUES(?,?,?,?)",
                a.code,required(a.name,100),a.category,a.auxiliary)==1,"科目编号已存在");
    }
    public void center(Center c) {
        require(db.update("INSERT IGNORE INTO erp_fin_center(name,department) VALUES(?,?)",
                required(c.name,100),required(c.department,100))==1,"成本中心已存在");
    }
    public List<Map<String,Object>> positions(boolean lock) {
        return db.queryForList("""
                SELECT i.product_id productId,p.product_name product,i.warehouse_id warehouseId,w.warehouse_name warehouse,
                i.quantity FROM erp_inventory i JOIN erp_product p ON p.product_id=i.product_id
                JOIN erp_warehouse w ON w.id=i.warehouse_id WHERE i.quantity>0 ORDER BY i.product_id,i.warehouse_id
                """+(lock?" FOR UPDATE":""));
    }
    public List<Map<String,Object>> openItems(boolean lock) {
        return db.queryForList("""
                SELECT id,order_no orderNo,partner_name partner,partner_id partnerId,kind,posted-settled balance
                FROM erp_trade_order WHERE posted<>settled ORDER BY id
                """+(lock?" FOR UPDATE":""));
    }
    public void open(Opening o,long actor) {
        require(lock()==null,"账套已启用");
        LocalDate today=db.queryForObject("SELECT CURRENT_DATE",LocalDate.class);
        require(!month(o.period).isAfter(YearMonth.from(today)) && month(o.period).getYear()>=2000,"请选择不晚于本月的启用期间");
        require(o.positions!=null,"请核实库存期初");
        require(db.queryForObject("SELECT COUNT(*) FROM erp_ops_advance WHERE state IN ('PAID','LINKED')",Integer.class)==0,
                "请先核销已支付的员工借款再启用账套");
        require(db.queryForObject("""
                SELECT COUNT(*) FROM erp_ops_job j WHERE j.state NOT IN ('DONE','CANCELLED')
                AND (EXISTS (SELECT 1 FROM erp_ops_stock s WHERE s.job_id=j.id AND s.action='I')
                  OR EXISTS (SELECT 1 FROM erp_ops_charge c WHERE c.job_id=j.id AND c.kind='TIME' AND c.state='APPROVED'))
                """,Integer.class)==0,"请先结清已领料或已确认工时的在制工单后再启用账套");
        db.update("INSERT INTO erp_fin_period(period) VALUES(?)",o.period);
        db.update("UPDATE erp_fin_book SET name=?,period=?,opened_at=NOW(3),opened_by=? WHERE id=1",
                required(o.name,100),o.period,actor);
        List<Line> lines=new ArrayList<>();
        add(lines,line("1001",money(o.cash)));
        add(lines,line("1002",money(o.bank)));
        add(lines,line("4001",money(o.capital).negate()));
        for(var r:openItems(true)) {
            BigDecimal balance=decimal(r.get("balance"));
            boolean sale="SALE".equals(r.get("kind"));
            add(lines,line(sale?"1122":"2202",sale?balance:balance.negate(),r.get("kind")+":"+r.get("partnerId"),""));
            db.update("INSERT INTO erp_fin_open_item(order_id,order_no,partner,kind,balance) VALUES(?,?,?,?,?)",
                    r.get("id"),r.get("orderNo"),r.get("partner"),r.get("kind"),balance);
        }
        var locked=positions(true);
        require(o.positions.size()==locked.size(),"库存已变化，请刷新核对");
        Map<String,StockKey> costs=new HashMap<>();
        for(var k:o.positions) costs.put(k.productId+":"+k.warehouseId,k);
        for(var r:locked) {
            var k=costs.get(r.get("productId")+":"+r.get("warehouseId"));
            require(k!=null && k.quantity==number(r.get("quantity")),"库存数量已变化，请刷新核对");
            BigDecimal value=money(k.unitCost).multiply(BigDecimal.valueOf(k.quantity));
            db.update("INSERT INTO erp_fin_stock(product_id,warehouse_id,quantity,valuation) VALUES(?,?,?,?)",
                    k.productId,k.warehouseId,k.quantity,value);
            add(lines,line("1405",value,Long.toString(k.warehouseId),""));
        }
        if(o.other!=null) for(var l:o.other) {
            require(!Set.of("1001","1002","1122","1221","2202","1405","4001","5001").contains(required(l.account,20)),"受控科目应从期初明细初始化");
            String category=category(l.account);
            require(!Set.of("INCOME","EXPENSE").contains(category),"期初损益请结转至未分配利润");
            lines.add(l);
        }
        if(!lines.isEmpty()) post("OPEN","期初余额",lines,actor);
        db.update("INSERT INTO erp_fin_source SELECT CONCAT('I:',id),?,1 FROM erp_inventory_log",o.period);
        db.update("INSERT INTO erp_fin_source SELECT CONCAT('T:',id),?,1 FROM erp_trade_entry",o.period);
        db.update("INSERT INTO erp_fin_source SELECT CONCAT('LAB:',id),?,1 FROM erp_ops_charge WHERE kind='TIME' AND state='APPROVED'",o.period);
        db.update("INSERT INTO erp_fin_source SELECT CONCAT('WIP:',id),?,1 FROM erp_ops_job WHERE state='DONE'",o.period);
    }
    public String category(String account) {
        var rows=db.queryForList("SELECT category FROM erp_fin_account WHERE code=?",String.class,account);
        require(!rows.isEmpty(),"科目不存在");
        return rows.getFirst();
    }
    static void balance(List<Line> lines) {
        require(lines!=null && lines.size()>=2,"请填写至少两条分录");
        BigDecimal net=ZERO;
        for(Line l:lines) {
            require(l!=null && (money(l.debit).signum()>0)!=(money(l.credit).signum()>0),"分录只能填一方正数");
            net=net.add(l.debit).subtract(l.credit);
        }
        require(net.signum()==0,"借贷不平，差额 "+net);
    }
    public void post(String source,String memo,List<Line> lines,long actor) {
        if(lines.isEmpty()) return;
        save(source,memo,lines,actor,true);
    }
    private void save(String source,String memo,List<Line> lines,long actor,boolean posted) {
        String p=current();
        balance(lines);
        require(db.update("""
                INSERT IGNORE INTO erp_fin_voucher(source,period,status,memo,actor,poster,posted_at)
                VALUES(?,?,?,?,?,?,IF(?,NOW(3),NULL))
                """,required(source,120),p,posted?"POSTED":"DRAFT",required(memo,200),actor,posted?actor:null,posted)==1,"来源已制证");
        Long id=db.queryForObject("SELECT id FROM erp_fin_voucher WHERE source=?",Long.class,source);
        var accounts=new HashMap<String,Map<String,Object>>();
        for(var a:db.queryForList("SELECT code,category,auxiliary FROM erp_fin_account")) accounts.put(a.get("code").toString(),a);
        for(Line l:lines) {
            var a=accounts.get(l.account);
            require(a!=null,"科目不存在");
            String aux=text(l.auxiliary,120),dept=text(l.department,100),project=text(l.project,100);
            switch(a.get("auxiliary").toString()) {
                case "NONE" -> {}
                case "DEPARTMENT" -> required(dept,100);
                case "PROJECT" -> required(project,100);
                case "CENTER" -> require(db.queryForObject("SELECT COUNT(*) FROM erp_fin_center WHERE name=?",Integer.class,aux)>0,"成本中心不存在");
                default -> required(aux,120);
            }
            String flow="CASH".equals(a.get("category"))?text(l.flow,16):"";
            if("CASH".equals(a.get("category")) && !source.equals("OPEN")) {
                require(Set.of("OPERATING","INVESTING","FINANCING").contains(flow) ||
                        (flow.equals("INTERNAL") && source.startsWith("TRANSFER:")),"资金科目需要指定现金流分类");
            }
            db.update("""
                    INSERT INTO erp_fin_line(voucher_id,account,debit,credit,auxiliary,department,project,cash_flow)
                    VALUES(?,?,?,?,?,?,?,?)
                    """,id,l.account,l.debit,l.credit,aux,dept,project,flow);
        }
    }
    public void manual(UUID id,Manual manual,long actor) {
        require(manual.lines!=null && manual.lines.size()<=100,"手工凭证最多 100 行");
        balance(manual.lines);
        for(Line l:manual.lines) require(!Set.of("1122","1123","1221","1405","1601","1602","2202","2203","5001").contains(required(l.account,20)),
                "请通过业务单据操作受控明细科目");
        save("MANUAL:"+id,manual.memo,manual.lines,actor,false);
    }
    public void change(Action input,long actor) {
        String p=current();
        var rows=db.queryForList("SELECT * FROM erp_fin_voucher WHERE id=? FOR UPDATE",input.voucherId);
        require(!rows.isEmpty(),"凭证不存在");
        var v=rows.getFirst();
        var status=v.get("status");
        if("REVERSE".equals(input.action)) {
            require(status.equals("POSTED") && v.get("source").toString().startsWith("MANUAL:"),"业务凭证应通过原业务冲回");
            var lines=db.query("SELECT * FROM erp_fin_line WHERE voucher_id=? ORDER BY id",(r,n)->
                new Line(r.getString("account"),r.getBigDecimal("credit"),r.getBigDecimal("debit"),r.getString("auxiliary"),
                        r.getString("department"),r.getString("project"),r.getString("cash_flow")),input.voucherId);
            save("REV:"+input.voucherId,required(input.reason,200),lines,actor,false);
            return;
        }
        require(p.equals(v.get("period")),"已结账月份不可修改");
        if("POST".equals(input.action)) {
            require(status.equals("APPROVED"),"请先独立复核");
            db.update("UPDATE erp_fin_voucher SET status='POSTED',poster=?,posted_at=NOW(3) WHERE id=?",actor,input.voucherId);
        } else {
            require(status.equals("DRAFT") && actor!=number(v.get("actor")),"制单与复核必须由不同人员完成");
            boolean reject="REJECT".equals(input.action);
            require(reject || "APPROVE".equals(input.action),"未知操作");
            db.update("UPDATE erp_fin_voucher SET status=?,reviewer=?,source=? WHERE id=?",reject?"REJECTED":"APPROVED",actor,
                    reject?"REJECTED:"+input.voucherId:v.get("source"),input.voucherId);
        }
    }
    public void expense(String ref,BigDecimal amount,String department,String project,long actor) {
        if(lock()==null || money(amount).signum()==0) return;
        String key="EXP:"+required(ref,100);
        if(db.queryForObject("SELECT COUNT(*) FROM erp_fin_voucher WHERE source=?",Integer.class,key)>0) return;
        post(key,"报销付款",List.of(new Line("6602",amount,ZERO,"",department,project,""),
                line("1002",amount.negate(),"","OPERATING")),actor);
    }
}
