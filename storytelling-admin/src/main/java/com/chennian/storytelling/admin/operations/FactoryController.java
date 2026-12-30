package com.chennian.storytelling.admin.operations;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.chennian.storytelling.admin.trade.TradeOrders;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@Profile({"acceptance","business"})
@Transactional
@RequiredArgsConstructor
@RequestMapping("/erp/mfg")
public class FactoryController extends Operations {
    private final TradeOrders orders;

    @GetMapping("/boms") @SaCheckPermission("erp:mfg:view")
    public ServerResponseEntity<?> engineering() {
        return success(Map.of("products",products(),"centers",list("SELECT * FROM erp_ops_center ORDER BY name"),
            "rows",list("""
                SELECT b.*,p.product_name,p.product_code,IF(b.active,'ACTIVE','ARCHIVED') state
                FROM erp_ops_bom b JOIN erp_product p ON p.product_id=b.product_id ORDER BY p.product_code,b.revision DESC
                """),"parts",list("SELECT l.*,p.product_name FROM erp_ops_part l JOIN erp_product p ON p.product_id=l.product_id"),
            "steps",list("SELECT r.*,c.name center FROM erp_ops_route r JOIN erp_ops_center c ON c.id=r.center_id ORDER BY r.seq")));
    }
    @PostMapping("/centers") @SaCheckPermission("erp:mfg:edit")
    public ServerResponseEntity<?> center(@RequestBody JsonNode body) {
        return commit("CENTER",body,i->{
            String name=i.text("name",100);
            require(count("SELECT COUNT(*) FROM erp_ops_center WHERE name=?",name)==0,"工作中心名称已存在");
            db.update("INSERT INTO erp_ops_center(id,name,capacity) VALUES(?,?,?)",i.id(),name,i.positive("capacity"));
        });
    }
    private Map<Long,MaterialPlan.Recipe> recipes() {
        var map=new HashMap<Long,MaterialPlan.Recipe>();
        for(var r:list("SELECT b.product_id parent_id,b.id,l.product_id,l.qty,l.mode FROM erp_ops_bom b JOIN erp_ops_part l ON b.id=l.bom_id WHERE b.active=1")) {
            map.computeIfAbsent(num(r,"parent_id"),k->new MaterialPlan.Recipe((String)r.get("id"),new ArrayList<>())).parts()
                    .add(new MaterialPlan.Part(num(r,"product_id"),(int)num(r,"qty"),(String)r.get("mode")));
        }
        return map;
    }
    @PostMapping("/boms/release") @SaCheckPermission("erp:mfg:edit")
    public ServerResponseEntity<?> release(@RequestBody JsonNode body) {
        return commit("BOM",body,i->{
            one("SELECT id FROM erp_ops_catalog WHERE id=1 FOR UPDATE");
            var graph=recipes(); long product=i.key("productId");
            one("SELECT product_id FROM erp_product WHERE product_id=? AND status=1",product);
            var parts=new ArrayList<MaterialPlan.Part>(); var seen=new HashSet<Long>();
            for(var item:i.rows("parts")) {
                long key=item.key("productId"); require(seen.add(key),"重复的物料明细");
                one("SELECT product_id FROM erp_product WHERE product_id=? AND status=1",key);
                parts.add(new MaterialPlan.Part(key,item.positive("quantity"),item.text("mode",10)));
            }
            graph.put(product,new MaterialPlan.Recipe(i.id(),parts));
            new MaterialPlan(graph).explode(product,1);
            int version=count("SELECT COALESCE(MAX(revision),0)+1 FROM erp_ops_bom WHERE product_id=?",product);
            db.update("UPDATE erp_ops_bom SET active=0 WHERE product_id=?",product);
            db.update("INSERT INTO erp_ops_bom(id,product_id,revision,active) VALUES(?,?,?,1)",i.id(),product,version);
            for(var p:parts) db.update("INSERT INTO erp_ops_part(bom_id,product_id,qty,mode) VALUES(?,?,?,?)",i.id(),p.product(),p.quantity(),p.mode());
            int seq=0;
            for(var step:i.rows("steps")) {
                String center=step.ref("centerId"); one("SELECT id FROM erp_ops_center WHERE id=?",center);
                db.update("INSERT INTO erp_ops_route(bom_id,seq,title,center_id,minutes) VALUES(?,?,?,?,?)",i.id(),++seq,step.text("title",100),center,step.positive("minutes"));
            }
        });
    }

    private static final String NEEDS="""
        SELECT n.*,p.product_name,p.product_code,COALESCE(s.available_quantity,0) available,
        COALESCE((SELECT SUM(t.quantity-t.fulfilled) FROM erp_trade_line t JOIN erp_trade_order o ON o.id=t.order_id
            AND o.revision=t.revision WHERE o.kind='PURCHASE' AND o.state IN ('APPROVED','PARTIAL')
            AND t.product_id=n.product_id AND t.warehouse_id=j.warehouse_id AND o.delivery_on<=j.due),0) inbound,
        COALESCE((SELECT SUM(GREATEST(x.qty-x.issued,0)) FROM erp_ops_need x JOIN erp_ops_job earlier ON x.job_id=earlier.id
            WHERE x.product_id=n.product_id AND earlier.warehouse_id=j.warehouse_id AND earlier.state IN ('PLAN','READY','RUNNING')
            AND (earlier.due,earlier.created_at,earlier.id)<(j.due,j.created_at,j.id)),0) prior_need
        FROM erp_ops_need n JOIN erp_ops_job j ON j.id=n.job_id JOIN erp_product p ON p.product_id=n.product_id
        LEFT JOIN erp_inventory s ON s.product_id=n.product_id AND s.warehouse_id=j.warehouse_id
        """;
    private static int shortage(Map<String,Object> row) {
        long free=Math.max(0,num(row,"available")+num(row,"inbound")-num(row,"prior_need"));
        return (int)Math.max(0,num(row,"qty")-num(row,"issued")-free);
    }
    @GetMapping("/work-orders") @SaCheckPermission(value={"erp:mfg:plan","erp:mfg:jobs"},mode=SaMode.OR)
    public ServerResponseEntity<?> jobs() {
        var needs=list(NEEDS+" ORDER BY j.due,p.product_code"); needs.forEach(r->r.put("shortage",shortage(r)));
        var result=new LinkedHashMap<String,Object>();
        result.put("needs",needs); result.put("warehouses",warehouses()); result.put("employees",employees()); result.put("lots",lots());
        result.put("devices",list("SELECT id,name,center_id,state FROM erp_ops_device ORDER BY name"));
        result.put("projects",list("SELECT id,name FROM erp_ops_project WHERE delivered IS NULL"));
        result.put("boms",list("SELECT b.id,CONCAT(p.product_code,' · ',p.product_name,' / V',b.revision) name FROM erp_ops_bom b JOIN erp_product p ON p.product_id=b.product_id WHERE b.active=1 AND p.status=1"));
        result.put("rows",list("""
            SELECT j.*,p.product_name,p.product_code,b.revision,w.warehouse_name,r.title,r.center_id,c.name center,e.name employee,
                r.minutes*j.qty planned_minutes,c.capacity,pr.name project,
                (SELECT SUM(n.price*n.issued) FROM erp_ops_need n WHERE n.job_id=j.id) material,
                COALESCE((SELECT SUM(a.amount) FROM erp_ops_charge a WHERE a.job_id=j.id AND a.state='APPROVED'),0) labor
            FROM erp_ops_job j JOIN erp_ops_bom b ON j.bom_id=b.id JOIN erp_product p ON p.product_id=b.product_id
            JOIN erp_warehouse w ON w.id=j.warehouse_id JOIN erp_ops_route r ON r.bom_id=j.bom_id AND r.seq=j.stage
            JOIN erp_ops_center c ON c.id=r.center_id LEFT JOIN erp_ops_project pr ON pr.id=j.project_id
            LEFT JOIN erp_ops_employee e ON e.id=j.employee_id ORDER BY j.created_at DESC
            """));
        result.put("reports",list("SELECT a.*,r.title,e.name FROM erp_ops_report a JOIN erp_ops_job j ON a.job_id=j.id JOIN erp_ops_route r ON r.bom_id=j.bom_id AND r.seq=a.seq JOIN erp_ops_employee e ON e.id=a.employee_id ORDER BY a.reported DESC"));
        result.put("moves",list("SELECT s.*,p.product_name FROM erp_ops_stock s JOIN erp_product p ON p.product_id=s.product_id WHERE s.action<>'M' ORDER BY s.created_at DESC"));
        return success(result);
    }
    private void plan(String id,String bom,long warehouse,int qty,LocalDate due,String project,String parent) {
        activeProject(project);
        one("SELECT id FROM erp_warehouse WHERE id=? AND status=1",warehouse);
        one("SELECT id FROM erp_ops_catalog WHERE id=1 FOR UPDATE");
        long product=num(one("SELECT product_id FROM erp_ops_bom WHERE active=1 AND id=?",bom),"product_id");
        var requirements=new MaterialPlan(recipes()).explode(product,qty);
        db.update("INSERT INTO erp_ops_job(id,bom_id,warehouse_id,project_id,parent_id,qty,due,state) VALUES(?,?,?,?,?,?,?,'PLAN')",id,bom,warehouse,project,parent,qty,due);
        requirements.forEach((part,need)->require(db.update("""
            INSERT INTO erp_ops_need(job_id,product_id,qty,price,source_bom)
            SELECT ?,product_id,?,purchase_price,? FROM erp_product WHERE product_id=? AND status=1
            """,id,need.quantity(),need.sourceBom(),part)==1,"明细物料已停用"));
    }
    @PostMapping("/mrp/runs") @SaCheckPermission("erp:mfg:release")
    public ServerResponseEntity<?> plan(@RequestBody JsonNode body) {
        return commit("MRP",body,i->plan(i.id(),i.ref("bomId"),i.key("warehouseId"),i.positive("quantity"),i.date("due"),i.maybeRef("projectId"),null));
    }
    @PostMapping("/mrp/{action:supply|release|cancel}") @SaCheckPermission("erp:mfg:release")
    public ServerResponseEntity<?> schedule(@PathVariable String action,@RequestBody JsonNode body) {
        return commit("MRP_"+action,body,i->{
            String id=i.ref("jobId"); var job=one("SELECT * FROM erp_ops_job WHERE id=? AND state='PLAN' FOR UPDATE",id);
            if(!"supply".equals(action)) {
                if("cancel".equals(action)) require(job.get("parent_id")==null && count("SELECT COUNT(*) FROM erp_ops_need WHERE job_id=? AND (purchase_id IS NOT NULL OR child_id IS NOT NULL)",id)==0,"有关联单据的计划不可作废");
                db.update("UPDATE erp_ops_job SET state=? WHERE id=?","release".equals(action)?"READY":"CANCELLED",id); return;
            }
            long product=i.key("productId"), warehouse=num(job,"warehouse_id");
            var need=one(NEEDS+" WHERE n.job_id=? AND n.product_id=?",id,product);
            int qty=shortage(need);
            require(qty>0 && qty==i.positive("quantity") && need.get("purchase_id")==null && need.get("child_id")==null,"净需求已变化或已转单，请刷新");
            if(need.get("source_bom")==null) {
                orders.request(new TradeOrders.Request(UUID.fromString(i.id()),product,warehouse,qty,"生产计划 "+id),actor());
                db.update("UPDATE erp_ops_need SET purchase_id=? WHERE job_id=? AND product_id=?",i.id(),id,product);
            } else {
                plan(i.id(),(String)need.get("source_bom"),warehouse,qty,LocalDate.parse(job.get("due").toString()),(String)job.get("project_id"),id);
                db.update("UPDATE erp_ops_need SET child_id=? WHERE job_id=? AND product_id=?",i.id(),id,product);
            }
        });
    }
    @PostMapping("/work-orders/{action:issue|extra|return}") @SaCheckPermission("erp:mfg:issue")
    public ServerResponseEntity<?> material(@PathVariable String action,@RequestBody JsonNode body) {
        return commit("MATERIAL_"+action,body,i->{
            String job=i.ref("jobId"); long product=i.key("productId"); int qty=i.positive("quantity");
            var order=one("SELECT warehouse_id FROM erp_ops_job WHERE id=? AND state IN ('READY','RUNNING') FOR UPDATE",job);
            var need=one("SELECT * FROM erp_ops_need WHERE job_id=? AND product_id=? FOR UPDATE",job,product);
            boolean back="return".equals(action); int delta=back?-qty:qty;
            long after=num(need,"issued")+delta;
            require(after>=0 && after<=Integer.MAX_VALUE,"退料不得超过实际领用量");
            require(!"issue".equals(action)||after<=num(need,"qty"),"超计划请改用补料并填写原因");
            String lot=i.text("lot",64);
            if(back) require(count("SELECT COALESCE(SUM(IF(action='R',-qty,qty)),0) FROM erp_ops_stock WHERE job_id=? AND product_id=? AND lot=?",job,product,lot)>=qty,"原批次可退数量不足");
            String reason="issue".equals(action)?"工单领料":(back?"工单退料 ":"工单补料 ")+i.text("note",100);
            stock(i,back?"R":"I",job,product,num(order,"warehouse_id"),qty,decimal(need,"price").multiply(BigDecimal.valueOf(qty)),lot,reason+" "+job);
            db.update("UPDATE erp_ops_need SET issued=? WHERE job_id=? AND product_id=?",after,job,product);
        });
    }
    @PostMapping("/work-orders/{action:dispatch|report}") @SaCheckPermission("erp:mfg:work")
    public ServerResponseEntity<?> work(@PathVariable String action,@RequestBody JsonNode body) {
        return commit("WORK_"+action,body,i->{
            String job=i.ref("jobId"); boolean start="dispatch".equals(action);
            var order=one("""
                SELECT j.*,r.center_id,b.product_id FROM erp_ops_job j JOIN erp_ops_route r ON j.bom_id=r.bom_id AND j.stage=r.seq
                JOIN erp_ops_bom b ON b.id=j.bom_id WHERE j.id=? AND j.state=? FOR UPDATE
                """,job,start?"READY":"RUNNING");
            int stage=(int)num(order,"stage");
            require(stage==i.positive("stage"),"工序已变化，请刷新");
            String device=start?i.maybeRef("deviceId"):(String)order.get("device_id");
            if (device!=null) {
                one("SELECT id FROM erp_ops_device WHERE id=? AND center_id=? AND state='READY' FOR UPDATE",device,order.get("center_id"));
                require(!start||count("SELECT COUNT(*) FROM erp_ops_job WHERE device_id=? AND state='RUNNING'",device)==0,"设备正在执行其他工单");
            } else require(count("SELECT COUNT(*) FROM erp_ops_device WHERE center_id=?",order.get("center_id"))==0,"此工作中心需要选择可用设备");
            require(count("SELECT COUNT(*) FROM erp_ops_need WHERE job_id=? AND issued<qty",job)==0,"尚有物料未领足");
            require(count("SELECT COUNT(*) FROM erp_ops_inspection WHERE job_id=? AND state<>'CLOSED'",job)==0,"请先处理过程检验");
            if(start) {
                String employee=i.ref("employeeId"); employee(employee);
                require(count("SELECT COUNT(*) FROM erp_ops_workday WHERE employee_id=? AND work_date=CURRENT_DATE AND hours=0",employee)==0,"员工今日休息");
                db.update("UPDATE erp_ops_job SET state='RUNNING',employee_id=?,device_id=? WHERE id=?",employee,device,job);
            } else {
                int quantity=(int)num(order,"qty");
                db.update("INSERT INTO erp_ops_report(id,job_id,seq,device_id,employee_id,qty,minutes) VALUES(?,?,?,?,?,?,?)",
                        i.id(),job,stage,device,order.get("employee_id"),quantity,i.positive("minutes"));
                boolean last=count("SELECT COUNT(*) FROM erp_ops_route WHERE bom_id=? AND seq>?",order.get("bom_id"),stage)==0;
                if(last) {
                    require(count("SELECT COUNT(*) FROM erp_ops_charge WHERE job_id=? AND state='PENDING'",job)==0,"请先完成关联工时审批");
                    db.update("UPDATE erp_ops_job SET state='INSPECT' WHERE id=?",job);
                    db.update("INSERT INTO erp_ops_inspection(id,kind,job_id,lot,product_id,standard,qty) VALUES(?,'FINAL',?,?,?,?,?)",
                            i.id(),job,i.text("lot",64),order.get("product_id"),i.text("standard",200),quantity);
                } else db.update("UPDATE erp_ops_job SET stage=stage+1,state='READY',device_id=NULL,employee_id=NULL WHERE id=?",job);
            }
        });
    }
}
