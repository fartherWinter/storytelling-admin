package com.chennian.storytelling.admin.operations;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.chennian.storytelling.admin.accounting.BookService;
import com.chennian.storytelling.admin.accounting.BudgetService;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@Profile({"acceptance","business"})
@Transactional
@RequiredArgsConstructor
@RequestMapping("/erp/projects")
public class DeliveryController extends Operations {
    private final BudgetService budgets;
    private final BookService book;
    @GetMapping @SaCheckPermission("erp:projects:view")
    public ServerResponseEntity<?> projects() {
        var projects=list("""
           SELECT p.*,e.name leader,o.order_no,COALESCE(o.posted,0) revenue,
            COALESCE((SELECT SUM(n.issued*n.price) FROM erp_ops_need n JOIN erp_ops_job j ON n.job_id=j.id
                      WHERE j.project_id=p.id AND j.parent_id IS NULL),0) material,
            COALESCE((SELECT SUM(a.amount) FROM erp_ops_charge a WHERE a.project_id=p.id AND a.kind='TIME' AND a.state='APPROVED'),0) labor,
            COALESCE((SELECT SUM(a.amount) FROM erp_ops_charge a WHERE a.project_id=p.id AND a.kind='EXPENSE' AND a.state IN ('APPROVED','SETTLED')),0) expenses
           FROM erp_ops_project p JOIN erp_ops_employee e ON e.id=p.lead_id LEFT JOIN erp_trade_order o ON p.sale_id=o.id
           ORDER BY p.delivered IS NOT NULL,p.deadline
           """);
        for(var r:projects) {
            var cost=decimal(r,"material").add(decimal(r,"expenses")).add(decimal(r,"labor"));
            r.put("cost",cost); r.put("margin",decimal(r,"revenue").subtract(cost));
            r.put("available",decimal(r,"budget").subtract(cost));
        }
        return success(Map.of("rows",projects,"employees",employees(),"sales",list("""
            SELECT o.id,CONCAT(o.order_no,' · ',o.partner_name) name FROM erp_trade_order o
            WHERE kind='SALE' AND state IN ('APPROVED','PARTIAL','COMPLETED','CLOSED') AND NOT EXISTS
            (SELECT 1 FROM erp_ops_project p WHERE p.sale_id=o.id) ORDER BY created_at DESC
            """),"tasks",list("""
            SELECT t.*,e.name assignee,b.title depends FROM erp_ops_task t JOIN erp_ops_employee e ON e.id=t.employee_id
            LEFT JOIN erp_ops_task b ON b.id=t.predecessor ORDER BY t.starts,t.due
            """)));
    }
    @PostMapping @SaCheckPermission("erp:projects:edit")
    public ServerResponseEntity<?> create(@RequestBody JsonNode body) {
        return commit("PROJECT",body,i->{
            String lead=i.ref("leadId"), sale=i.maybeRef("saleId"), name=i.text("name",100);
            employee(lead);
            if(sale!=null) one("SELECT id FROM erp_trade_order WHERE id=? AND kind='SALE' AND state IN ('APPROVED','PARTIAL','COMPLETED','CLOSED') FOR UPDATE",sale);
            require(count("SELECT COUNT(*) FROM erp_ops_project WHERE name=? OR sale_id=?",name,sale)==0,"项目名或关联销售单已存在");
            db.update("INSERT INTO erp_ops_project(id,name,lead_id,sale_id,budget,deadline) VALUES(?,?,?,?,?,?)",i.id(),name,lead,sale,i.money("budget"),i.date("deadline"));
        });
    }
    @PostMapping("/tasks") @SaCheckPermission("erp:projects:edit")
    public ServerResponseEntity<?> task(@RequestBody JsonNode body) {
        return commit("TASK",body,i->{
            String id=i.ref("projectId"), employee=i.ref("employeeId"), prev=i.maybeRef("predecessor"),kind=i.text("kind",16);
            employee(employee); activeProject(id);
            require(Set.of("TASK","MILESTONE","RISK").contains(kind),"任务类型不正确");
            var starts=i.date("starts"); var due=i.date("due"); require(!due.isBefore(starts),"计划结束日早于开始日");
            if(prev!=null) one("SELECT id FROM erp_ops_task WHERE id=? AND project_id=? AND due<=?",prev,id,starts);
            db.update("INSERT INTO erp_ops_task(id,project_id,title,kind,employee_id,predecessor,starts,due) VALUES(?,?,?,?,?,?,?,?)",
                i.id(),id,i.text("title",100),kind,employee,prev,starts,due);
        });
    }
    @PostMapping("/tasks/finish") @SaCheckPermission("erp:projects:edit")
    public ServerResponseEntity<?> finish(@RequestBody JsonNode body) {
        return commit("FINISH",body,i->{
            String id=i.ref("taskId"); var task=one("SELECT * FROM erp_ops_task WHERE id=? AND finished IS NULL FOR UPDATE",id);
            if(task.get("predecessor")!=null) require(count("SELECT COUNT(*) FROM erp_ops_task WHERE id=? AND finished IS NOT NULL",task.get("predecessor"))==1,"前置任务尚未完成");
            db.update("UPDATE erp_ops_task SET finished=CURRENT_DATE,result=? WHERE id=?",i.text("note",200),id);
        });
    }
    @PostMapping("/deliver") @SaCheckPermission("erp:projects:edit")
    public ServerResponseEntity<?> deliver(@RequestBody JsonNode body) {
        return commit("DELIVER",body,i->{
            String id=i.ref("projectId"); activeProject(id);
            require(count("SELECT COUNT(*) FROM erp_ops_task WHERE project_id=? AND finished IS NULL",id)==0
                && count("SELECT COUNT(*) FROM erp_ops_job WHERE project_id=? AND state NOT IN ('DONE','CANCELLED')",id)==0
                && count("SELECT COUNT(*) FROM erp_ops_charge WHERE project_id=? AND state='PENDING'",id)==0,"仍有未结任务、风险、工单或待审费用");
            db.update("UPDATE erp_ops_project SET delivered=CURRENT_DATE,acceptance_note=? WHERE id=?",i.text("note",200),id);
        });
    }
    @GetMapping("/charges") @SaCheckPermission("erp:charges:view")
    public ServerResponseEntity<?> charges() {
        boolean shared=StpUtil.hasPermission("erp:charges:review") || StpUtil.hasPermission("erp:charges:settle") || StpUtil.hasPermission("erp:projects:view");
        return success(Map.of("employees",employees(),"projects",list("SELECT id,name FROM erp_ops_project WHERE delivered IS NULL"),
            "jobs",list("""
                SELECT j.id,CONCAT(LEFT(j.id,8),' · ',p.product_name) name,j.project_id FROM erp_ops_job j
                JOIN erp_ops_bom b ON j.bom_id=b.id JOIN erp_product p ON p.product_id=b.product_id WHERE j.state IN ('READY','RUNNING')
                """),"budgets",list("SELECT id,CONCAT(period,' · ',department,' · ',project,' / ',account) name FROM erp_fin_budget WHERE quota>spent+reserved"),
            "advances",list("""
                SELECT a.*,e.name employee,u.user_name owner,(a.owner_id=?) mine
                FROM erp_ops_advance a JOIN erp_ops_employee e ON e.id=a.employee_id
                LEFT JOIN sys_user u ON u.user_id=a.owner_id WHERE ?=1 OR a.owner_id=? ORDER BY a.created_at DESC
                """,actor(),shared?1:0,actor()),"rows",list("""
                SELECT a.*,p.name project,e.name employee,u.user_name owner,(a.owner_id=?) mine, a.amount-a.advance balance,
                 TIMESTAMPDIFF(MINUTE,a.started,a.ended) minutes FROM erp_ops_charge a JOIN erp_ops_employee e ON e.id=a.employee_id
                 LEFT JOIN erp_ops_project p ON p.id=a.project_id LEFT JOIN sys_user u ON u.user_id=a.owner_id
                 WHERE ?=1 OR a.owner_id=? ORDER BY a.created_at DESC
                """,actor(),shared?1:0,actor())));
    }
    static BigDecimal labor(BigDecimal rate,LocalDateTime start,LocalDateTime end) {
        require(start.isBefore(end)&&start.toLocalDate().equals(end.toLocalDate()),"工时须在同一天且结束晚于开始");
        return rate.multiply(BigDecimal.valueOf(ChronoUnit.MINUTES.between(start,end))).divide(BigDecimal.valueOf(60),2,RoundingMode.HALF_UP);
    }
    @PostMapping("/advances") @SaCheckPermission("erp:charges:submit")
    public ServerResponseEntity<?> advance(@RequestBody JsonNode body) {
        return commit("ADVANCE",body,i->{
            String employee=i.ref("employeeId"); employee(employee);
            var amount=i.money("amount"); require(amount.signum()>0,"借款须大于零");
            db.update("INSERT INTO erp_ops_advance(id,employee_id,amount,note,owner_id) VALUES(?,?,?,?,?)",i.id(),employee,amount,i.text("note",200),actor());
        });
    }
    @PostMapping("/advances/{action:approve|reject}") @SaCheckPermission("erp:charges:review")
    public ServerResponseEntity<?> reviewAdvance(@PathVariable String action,@RequestBody JsonNode body) {
        return commit("ADVANCE_"+action,body,i->{
            String id=i.ref("advanceId");
            var row=one("SELECT owner_id FROM erp_ops_advance WHERE id=? AND state='PENDING' FOR UPDATE",id);
            require(num(row,"owner_id")!=actor(),"申请人不能审核本人借款");
            db.update("UPDATE erp_ops_advance SET state=?,reviewer_id=?,comment=? WHERE id=?",
                    "approve".equals(action)?"APPROVED":"REJECTED",actor(),i.text("comment",200),id);
        });
    }
    @PostMapping("/advances/pay") @SaCheckPermission("erp:charges:settle")
    public ServerResponseEntity<?> payAdvance(@RequestBody JsonNode body) {
        return commit("ADVANCE_PAY",body,i->{
            String id=i.ref("advanceId");
            var row=one("SELECT * FROM erp_ops_advance WHERE id=? AND state='APPROVED' FOR UPDATE",id);
            var amount=decimal(row,"amount"); boolean booked=book.lock()!=null;
            if(booked) book.post("ADV:"+id,"员工预借款",List.of(
                new BookService.Line("1221",amount,BigDecimal.ZERO,(String)row.get("employee_id"),"","",""),
                new BookService.Line("1002",BigDecimal.ZERO,amount,"","","","OPERATING")),actor());
            db.update("UPDATE erp_ops_advance SET state='PAID',paid_by=?,payment_voucher=?,paid_at=NOW(3),booked=? WHERE id=?",
                    actor(),i.text("voucher",120),booked,id);
        });
    }
    @PostMapping("/charges") @SaCheckPermission("erp:charges:submit")
    public ServerResponseEntity<?> submit(@RequestBody JsonNode body) {
        return commit("CHARGE",body,i->{
            String kind=i.text("kind",12), employee=i.ref("employeeId"), project=i.maybeRef("projectId"), job=i.maybeRef("jobId");
            var record=employee(employee);
            if(job!=null) {
                var order=one("SELECT project_id FROM erp_ops_job WHERE id=? AND state IN ('READY','RUNNING') FOR UPDATE",job);
                require(project==null || Objects.equals(order.get("project_id"),project),"请选择工单所属的项目");
                project=(String)order.get("project_id");
            }
            activeProject(project);
            BigDecimal amount, advance=BigDecimal.ZERO; LocalDateTime start=null,end=null; Long budget=null;
            String advanceId=i.maybeRef("advanceId");
            require(i.optional("advance",24).isEmpty()||i.money("advance").signum()==0,"请选择已实际支付的借款，不可手填抵扣金额");
            if("TIME".equals(kind)) {
                require(advanceId==null,"工时不能关联借款");
                require(project!=null||job!=null,"请关联项目或工单");
                start=i.time("started"); end=i.time("ended"); amount=labor(decimal(record,"rate"),start,end);
                require(!start.toLocalDate().isBefore(java.time.LocalDate.parse(record.get("hired").toString())),"工时早于入职日期");
                require(count("SELECT COUNT(*) FROM erp_ops_charge WHERE employee_id=? AND state<>'REJECTED' AND started<? AND ended>?",employee,end,start)==0,"工时与已有记录重叠");
                int used=count("SELECT COALESCE(SUM(TIMESTAMPDIFF(MINUTE,started,ended)),0) FROM erp_ops_charge WHERE employee_id=? AND DATE(started)=? AND state<>'REJECTED'",employee,start.toLocalDate());
                var capacity=db.queryForObject("SELECT COALESCE((SELECT hours FROM erp_ops_workday WHERE employee_id=? AND work_date=?),8)*60",BigDecimal.class,employee,start.toLocalDate());
                require(capacity.compareTo(BigDecimal.valueOf(used+ChronoUnit.MINUTES.between(start,end)))>=0,"工时超过员工当日可用工时");
            } else {
                require("EXPENSE".equals(kind)&&job==null,"费用请关联项目，不能作为工单人工成本");
                amount=i.money("amount"); budget=i.maybeKey("budgetId");
                if(advanceId!=null) {
                    var borrowed=one("SELECT amount FROM erp_ops_advance WHERE id=? AND employee_id=? AND owner_id=? AND state='PAID' FOR UPDATE",
                            advanceId,employee,actor());
                    advance=decimal(borrowed,"amount");
                }
                require(amount.signum()>0 || (advanceId!=null && budget==null),"请填写实际费用；全额退回借款不应占用预算");
                if(budget!=null) budgets.reserve("OPS:"+i.id(),budget,amount,actor());
            }
            db.update("""
                INSERT INTO erp_ops_charge(id,employee_id,project_id,job_id,budget_id,kind,started,ended,amount,advance,note,owner_id)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                """,i.id(),employee,project,job,budget,kind,start,end,amount,advance,i.text("note",200),actor());
            if(advanceId!=null) db.update("UPDATE erp_ops_advance SET state='LINKED',charge_id=? WHERE id=?",i.id(),advanceId);
        });
    }
    @PostMapping("/charges/{action:approve|reject}") @SaCheckPermission("erp:charges:review")
    public ServerResponseEntity<?> review(@PathVariable String action,@RequestBody JsonNode body) {
        return commit("REVIEW_"+action,body,i->{
            var id=i.ref("chargeId"); var row=one("SELECT * FROM erp_ops_charge WHERE id=? AND state='PENDING' FOR UPDATE",id);
            require(num(row,"owner_id")!=actor(),"申请人不能审核本人单据");
            boolean approved="approve".equals(action);
            if(!approved && row.get("budget_id")!=null) budgets.release("OPS:"+id,actor());
            if(!approved) db.update("UPDATE erp_ops_advance SET state='PAID',charge_id=NULL WHERE charge_id=? AND state='LINKED'",id);
            db.update("UPDATE erp_ops_charge SET state=?,reviewer_id=?,comment=? WHERE id=?",approved?"APPROVED":"REJECTED",actor(),i.text("comment",200),id);
        });
    }
    @PostMapping("/charges/settle") @SaCheckPermission("erp:charges:settle")
    public ServerResponseEntity<?> settle(@RequestBody JsonNode body) {
        return commit("REIMBURSE",body,i->{
            var id=i.ref("chargeId"); var row=one("""
                SELECT a.*,p.name project,d.dept_name FROM erp_ops_charge a JOIN erp_ops_employee e ON a.employee_id=e.id
                JOIN sys_dept d ON e.dept_id=d.dept_id LEFT JOIN erp_ops_project p ON p.id=a.project_id
                WHERE a.id=? AND a.kind='EXPENSE' AND a.state='APPROVED' FOR UPDATE
                """,id);
            var amount=decimal(row,"amount"); var delta=amount.subtract(decimal(row,"advance"));
            require(i.money("difference").compareTo(delta.abs())==0,"实付或退回金额须与核销差额一致");
            if(row.get("budget_id")!=null) budgets.execute("OPS:"+id,amount,actor());
            var loans=list("SELECT id,amount FROM erp_ops_advance WHERE charge_id=? AND state='LINKED' FOR UPDATE",id);
            String department=(String)row.get("dept_name"), project=Objects.toString(row.get("project"),"");
            if(loans.isEmpty()) {
                book.expense(id,amount,department,project,actor());
            } else {
                var loan=loans.getFirst();
                if(book.lock()!=null) book.post("EXP:"+id,"报销冲销员工借款",
                        reimbursement(amount,decimal(loan,"amount"),(String)row.get("employee_id"),department,project),actor());
                db.update("UPDATE erp_ops_advance SET state='SETTLED' WHERE id=?",loan.get("id"));
            }
            db.update("UPDATE erp_ops_charge SET state='SETTLED',settled_by=?,voucher=? WHERE id=?",actor(),i.text("voucher",120),id);
        });
    }
    static List<BookService.Line> reimbursement(BigDecimal amount,BigDecimal borrowed,String employee,String department,String project) {
        var lines=new ArrayList<BookService.Line>();
        var difference=amount.subtract(borrowed);
        if(amount.signum()>0) lines.add(new BookService.Line("6602",amount,BigDecimal.ZERO,"",department,project,""));
        lines.add(new BookService.Line("1221",BigDecimal.ZERO,borrowed,employee,"","",""));
        if(difference.signum()!=0) lines.add(new BookService.Line("1002",difference.negate().max(BigDecimal.ZERO),
                difference.max(BigDecimal.ZERO),"","","","OPERATING"));
        return lines;
    }
}
