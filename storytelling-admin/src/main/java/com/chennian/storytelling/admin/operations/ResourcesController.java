package com.chennian.storytelling.admin.operations;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.context.annotation.Profile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@Profile({"acceptance","business"})
@Transactional
@RequestMapping("/erp")
public class ResourcesController extends Operations {
    @GetMapping("/people/employees") @SaCheckPermission("erp:people:view")
    public ServerResponseEntity<?> people() {
        return success(Map.of("rows",list("""
            SELECT e.*,d.dept_name department,u.user_name account,
              CASE WHEN e.ended IS NOT NULL THEN 'LEFT' WHEN e.hired>CURRENT_DATE THEN 'FUTURE' ELSE 'ACTIVE' END state
            FROM erp_ops_employee e JOIN sys_dept d ON d.dept_id=e.dept_id LEFT JOIN sys_user u ON u.user_id=e.user_id ORDER BY e.code
            """),"departments",list("SELECT dept_id id,dept_name name FROM sys_dept WHERE status='0' AND del_flag='0'"),
            "users",list("SELECT user_id id,user_name name FROM sys_user WHERE status=0 AND del_flag=0 ORDER BY user_name"),
            "calendar",list("SELECT c.*,e.name FROM erp_ops_workday c JOIN erp_ops_employee e ON e.id=c.employee_id ORDER BY work_date DESC"),
            "history",list("""
                SELECT e.name,v.created_at,v.action,JSON_UNQUOTE(JSON_EXTRACT(v.payload,'$.title')) title,
                  JSON_UNQUOTE(JSON_EXTRACT(v.payload,'$.note')) note, d.dept_name department
                FROM erp_ops_event v JOIN erp_ops_employee e ON e.id=COALESCE(JSON_UNQUOTE(JSON_EXTRACT(v.payload,'$.employeeId')),v.id)
                LEFT JOIN sys_dept d ON d.dept_id=JSON_UNQUOTE(JSON_EXTRACT(v.payload,'$.departmentId'))
                WHERE v.action IN ('HIRE','TRANSFER','LEAVE') ORDER BY v.created_at DESC
                """)));
    }
    @PostMapping("/people/employees") @SaCheckPermission("erp:people:edit")
    public ServerResponseEntity<?> hire(@RequestBody JsonNode body) {
        return commit("HIRE",body,i->{
            long dept=i.key("departmentId"); var user=i.maybeKey("userId");
            one("SELECT dept_id FROM sys_dept WHERE dept_id=? AND status='0' AND del_flag='0'",dept);
            if(user!=null) one("SELECT user_id FROM sys_user WHERE user_id=? AND status=0 AND del_flag=0 FOR UPDATE",user);
            require(count("SELECT COUNT(*) FROM erp_ops_employee WHERE code=? OR user_id=?",i.text("code",40),user)==0,"员工编号或系统账号已关联");
            db.update("INSERT INTO erp_ops_employee(id,code,name,dept_id,title,skills,rate,hired,user_id) VALUES(?,?,?,?,?,?,?,?,?)",
                    i.id(),i.text("code",40),i.text("name",100),dept,i.text("title",100),i.optional("skills",200),i.money("rate"),i.date("hired"),user);
        });
    }
    @PostMapping("/people/employees/{action:transfer|leave|calendar}") @SaCheckPermission("erp:people:edit")
    public ServerResponseEntity<?> change(@PathVariable String action,@RequestBody JsonNode body) {
        return commit(action.toUpperCase(java.util.Locale.ROOT),body,i->{
            String id=i.ref("employeeId"); employee(id);
            switch(action) {
                case "transfer" -> {
                    var dept=i.key("departmentId");
                    one("SELECT dept_id FROM sys_dept WHERE dept_id=? AND status='0' AND del_flag='0'",dept);
                    db.update("UPDATE erp_ops_employee SET dept_id=?,title=?,skills=?,rate=? WHERE id=?",dept,i.text("title",100),i.optional("skills",200),i.money("rate"),id);
                }
                case "leave" -> {
                    i.text("note",200);
                    require(count("SELECT COUNT(*) FROM erp_ops_advance WHERE employee_id=? AND state NOT IN ('REJECTED','SETTLED')",id)==0,"请先核销员工借款");
                    require(count("SELECT COUNT(*) FROM erp_ops_job WHERE employee_id=? AND state='RUNNING'",id)==0
                            && count("SELECT COUNT(*) FROM erp_ops_task WHERE employee_id=? AND finished IS NULL",id)==0
                            && count("SELECT COUNT(*) FROM erp_ops_project WHERE lead_id=? AND delivered IS NULL",id)==0,"请先完成或交接在制工单与项目任务");
                    db.update("UPDATE erp_ops_employee SET ended=CURRENT_DATE WHERE id=?",id);
                }
                case "calendar" -> {
                    var date=i.date("date"); var hours=i.money("hours");
                    require(hours.compareTo(BigDecimal.valueOf(24))<=0,"每日工时不可超过 24 小时");
                    require(hours.multiply(BigDecimal.valueOf(60)).compareTo(db.queryForObject("""
                        SELECT COALESCE(SUM(TIMESTAMPDIFF(MINUTE,started,ended)),0) FROM erp_ops_charge
                        WHERE employee_id=? AND DATE(started)=? AND state<>'REJECTED'
                        """,BigDecimal.class,id,date))>=0,"当天已报工时超过新上限");
                    db.update("INSERT INTO erp_ops_workday(employee_id,work_date,hours) VALUES(?,?,?) ON DUPLICATE KEY UPDATE hours=VALUES(hours)",id,date,hours);
                }
            }
        });
    }

    @GetMapping("/maintenance/equipment") @SaCheckPermission("erp:maintenance:view")
    public ServerResponseEntity<?> devices() {
        return success(Map.of("rows",list("""
            SELECT d.*,c.name center,a.code asset_code, r.id ticket,r.started,r.reason, DATEDIFF(d.next_due,CURRENT_DATE) days_left
            FROM erp_ops_device d JOIN erp_ops_center c ON d.center_id=c.id LEFT JOIN erp_fin_asset a ON a.id=d.asset_id
            LEFT JOIN erp_ops_repair r ON r.device_id=d.id AND r.ended IS NULL ORDER BY d.next_due,d.name
            """),"repairs",list("""
            SELECT r.*,d.name,TIMESTAMPDIFF(MINUTE,r.started,COALESCE(r.ended,NOW())) minutes,
             (SELECT SUM(amount) FROM erp_ops_stock s WHERE s.job_id=r.id) parts_cost
            FROM erp_ops_repair r JOIN erp_ops_device d ON d.id=r.device_id ORDER BY r.started DESC
            """),"parts",list("""
            SELECT s.*,p.product_name,d.name FROM erp_ops_stock s JOIN erp_product p ON s.product_id=p.product_id
            JOIN erp_ops_repair r ON r.id=s.job_id JOIN erp_ops_device d ON d.id=r.device_id ORDER BY s.created_at DESC
            """),"assets",list("SELECT id,CONCAT(code,' · ',name) name FROM erp_fin_asset WHERE status='ACTIVE'"),
            "centers",list("SELECT id,name FROM erp_ops_center"),"products",products(),"warehouses",warehouses(),"lots",lots()));
    }
    @PostMapping("/maintenance/equipment") @SaCheckPermission("erp:maintenance:edit")
    public ServerResponseEntity<?> register(@RequestBody JsonNode body) {
        return commit("DEVICE",body,i->{
            Long asset=i.maybeKey("assetId");
            if(asset!=null) one("SELECT id FROM erp_fin_asset WHERE id=? AND status='ACTIVE' FOR UPDATE",asset);
            require(count("SELECT COUNT(*) FROM erp_ops_device WHERE name=? OR asset_id=?",i.text("name",100),asset)==0,"设备名或资产已登记");
            one("SELECT id FROM erp_ops_center WHERE id=?",i.ref("centerId"));
            require(i.positive("cycle")<=3650,"维保周期最多十年");
            db.update("INSERT INTO erp_ops_device(id,name,center_id,asset_id,cycle_days,next_due) VALUES(?,?,?,?,?,?)",
                    i.id(),i.text("name",100),i.ref("centerId"),asset,i.positive("cycle"),i.date("nextDue"));
        });
    }
    @PostMapping("/maintenance/tickets/{action:start|part|complete}") @SaCheckPermission("erp:maintenance:edit")
    public ServerResponseEntity<?> repair(@PathVariable String action,@RequestBody JsonNode body) {
        return commit("REPAIR_"+action,body,i->{
            if("start".equals(action)) {
                String id=i.ref("deviceId");
                one("SELECT id FROM erp_ops_device WHERE id=? AND state='READY' FOR UPDATE",id);
                var start=i.time("started");
                require(count("SELECT COUNT(*) FROM erp_ops_repair WHERE device_id=? AND (ended IS NULL OR ended>?)",id,start)==0,"停机时段重叠");
                db.update("UPDATE erp_ops_device SET state='DOWN' WHERE id=?",id);
                db.update("INSERT INTO erp_ops_repair(id,device_id,reason,started) VALUES(?,?,?,?)",i.id(),id,i.text("reason",200),start);
            } else {
                String id=i.ref("ticketId"); var ticket=one("SELECT device_id FROM erp_ops_repair WHERE id=? AND ended IS NULL FOR UPDATE",id);
                if("part".equals(action)) {
                    long product=i.key("productId"); int qty=i.positive("quantity");
                    var price=decimal(one("SELECT purchase_price FROM erp_product WHERE product_id=? AND status=1",product),"purchase_price");
                    stock(i,"M",id,product,i.key("warehouseId"),qty,price.multiply(BigDecimal.valueOf(qty)),i.text("lot",64),"维保领用 "+id);
                } else {
                    var end=i.time("ended");
                    require(db.update("UPDATE erp_ops_repair SET ended=?,resolution=? WHERE id=? AND started<?",end,i.text("resolution",200),id,end)==1,"结束时间须晚于停机时间");
                    db.update("UPDATE erp_ops_device SET state='READY',next_due=DATE_ADD(?,INTERVAL cycle_days DAY) WHERE id=?",end,ticket.get("device_id"));
                }
            }
        });
    }
}
