package com.chennian.storytelling.admin.operations;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.admin.trade.TradeLedger;
import com.chennian.storytelling.admin.trade.TradeOrders;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@Profile({"acceptance","business"})
@Transactional
@RequiredArgsConstructor
@RequestMapping("/erp/qms")
public class InspectionController extends Operations {
    private final TradeOrders orders;
    private final TradeLedger ledger;
    @GetMapping("/inspections") @SaCheckPermission("erp:qms:view")
    public ServerResponseEntity<?> queue() {
        return success(Map.of("rows",list("""
           SELECT i.*,p.product_name,p.product_code,i.qty-i.passed-i.scrapped remaining,o.order_no
           FROM erp_ops_inspection i JOIN erp_product p ON p.product_id=i.product_id
           LEFT JOIN erp_trade_line l ON l.id=i.purchase_line LEFT JOIN erp_trade_order o ON l.order_id=o.id ORDER BY i.created_at DESC
           """),"history",list("""
           SELECT d.*,u.user_name inspector, m.business_no FROM erp_ops_disposition d JOIN erp_ops_event v ON v.id=d.id
           LEFT JOIN sys_user u ON u.user_id=v.actor LEFT JOIN erp_trade_movement m ON m.entry_id=d.id ORDER BY d.recorded DESC
           """),"purchases",list("""
           SELECT l.id,CONCAT(o.order_no,' · ',l.product_name,' / ',l.warehouse_name) name,
             l.quantity-l.fulfilled-COALESCE((SELECT SUM(i.qty-i.passed-i.scrapped) FROM erp_ops_inspection i WHERE i.purchase_line=l.id),0) remaining
           FROM erp_trade_line l JOIN erp_trade_order o ON o.id=l.order_id AND o.revision=l.revision
           WHERE o.kind='PURCHASE' AND o.state IN ('APPROVED','PARTIAL') HAVING remaining>0
           """),"jobs",list("""
           SELECT j.id,CONCAT(LEFT(j.id,8),' · ',p.product_name,' / 工序 ',j.stage) name,j.qty FROM erp_ops_job j
           JOIN erp_ops_bom b ON b.id=j.bom_id JOIN erp_product p ON p.product_id=b.product_id WHERE j.state='RUNNING'
           """),"trace",list("SELECT s.*,p.product_name FROM erp_ops_stock s JOIN erp_product p ON s.product_id=p.product_id WHERE s.action<>'M' ORDER BY s.created_at")));
    }
    private TradeOrders.Order lockPurchase(long line) {
        var parent=one("SELECT order_id FROM erp_trade_line WHERE id=?",line);
        var order=orders.order((String)parent.get("order_id"),TradeOrders.Kind.PURCHASE,true);
        require(Set.of("APPROVED","PARTIAL").contains(order.state()),"采购单已关闭或不是待收货状态");
        return order;
    }
    @PostMapping("/inspections") @SaCheckPermission("erp:qms:decide")
    public ServerResponseEntity<?> inspect(@RequestBody JsonNode body) {
        return commit("INSPECTION",body,i->{
            String kind=i.text("kind",16); int qty=i.positive("quantity"); long product; Long line=null; String job=null;
            if("INCOMING".equals(kind)) {
                long id=i.key("lineId"); line=id;
                var order=lockPurchase(id);
                var entry=one("SELECT * FROM erp_trade_line WHERE id=? AND revision=? FOR UPDATE",line,order.revision());
                int remaining=(int)(num(entry,"quantity")-num(entry,"fulfilled"));
                InspectionHold.check(db,id,remaining,qty); product=num(entry,"product_id");
            } else {
                require("PROCESS".equals(kind),"请选择来料或过程检验");
                job=i.ref("jobId");
                var order=one("SELECT b.product_id,j.qty FROM erp_ops_job j JOIN erp_ops_bom b ON j.bom_id=b.id WHERE j.id=? AND j.state='RUNNING' FOR UPDATE",job);
                require(qty<=num(order,"qty"),"抽检数量超过工单数"); product=num(order,"product_id");
            }
            db.update("INSERT INTO erp_ops_inspection(id,kind,job_id,purchase_line,lot,product_id,standard,qty) VALUES(?,?,?,?,?,?,?,?)",
                i.id(),kind,job,line,i.text("lot",64),product,i.text("standard",200),qty);
        });
    }
    static BigDecimal cumulative(BigDecimal total,long passed,long planned) {
        return total.multiply(BigDecimal.valueOf(passed)).divide(BigDecimal.valueOf(planned),2,RoundingMode.HALF_UP);
    }
    @PostMapping("/inspections/{action:decide|rework|scrap}") @SaCheckPermission("erp:qms:decide")
    public ServerResponseEntity<?> decide(@PathVariable String action,@RequestBody JsonNode body) {
        return commit("QUALITY_"+action,body,i->{
            String id=i.ref("inspectionId"), note=i.text("note",200);
            var source=one("SELECT purchase_line,job_id FROM erp_ops_inspection WHERE id=?",id);
            var order=source.get("purchase_line")==null?null:lockPurchase(num(source,"purchase_line"));
            String job=(String)source.get("job_id");
            var work=job==null?null:one("SELECT * FROM erp_ops_job WHERE id=? FOR UPDATE",job);
            var row=one("SELECT * FROM erp_ops_inspection WHERE id=? AND state<>'CLOSED' FOR UPDATE",id);
            String state=(String)row.get("state"),kind=(String)row.get("kind");
            int remaining=(int)(num(row,"qty")-num(row,"passed")-num(row,"scrapped"));
            int passed=0,scrap=0; String next;
            if("decide".equals(action)) {
                require("PENDING".equals(state),"请先选择返工复检或处置隔离品");
                var value=i.number("passed",0); require(value.compareTo(BigDecimal.valueOf(remaining))<=0,"合格数量超过本批待检量");
                passed=value.intValue(); next=passed==remaining?"CLOSED":"QUARANTINE";
            } else {
                require("QUARANTINE".equals(state),"只能处置隔离品");
                if("rework".equals(action)) next="PENDING";
                else {
                    require(!"PROCESS".equals(kind),"在制品请先返工复检");
                    scrap=remaining; next="CLOSED";
                }
            }
            db.update("UPDATE erp_ops_inspection SET passed=passed+?,scrapped=scrapped+?,state=? WHERE id=?",passed,scrap,next,id);
            db.update("INSERT INTO erp_ops_disposition(id,inspection_id,action,qty,note) VALUES(?,?,?,?,?)",i.id(),id,action,"decide".equals(action)?passed:remaining,note);
            if(order!=null && passed>0) {
                var line=new TradeLedger.Movement(num(row,"purchase_line"),passed,null);
                var sourceLine=one("SELECT product_id,warehouse_id FROM erp_trade_line WHERE id=?",line.lineId());
                selectLot("TR:"+i.id()+":"+line.lineId(),num(sourceLine,"product_id"),num(sourceLine,"warehouse_id"),(String)row.get("lot"),true);
                var batch=new TradeLedger.Batch(UUID.fromString(i.id()),order.revision(),List.of(line),"来料检验 "+row.get("lot"));
                ledger.move(TradeOrders.Kind.PURCHASE,order.id(),batch,false,actor(),SecurityUtils.getUserName());
            }
            if("FINAL".equals(kind)) {
                require("INSPECT".equals(work.get("state")),"工单已处置");
                if(passed>0) {
                    var total=db.queryForObject("""
                      SELECT (SELECT SUM(price*issued) FROM erp_ops_need WHERE job_id=?) +
                        COALESCE((SELECT SUM(amount) FROM erp_ops_charge WHERE job_id=? AND state='APPROVED'),0)
                      """,BigDecimal.class,job,job);
                    long previous=num(work,"passed"), planned=num(work,"qty");
                    var cost=cumulative(total,previous+passed,planned).subtract(cumulative(total,previous,planned));
                    stock(i,"F",job,num(row,"product_id"),num(work,"warehouse_id"),passed,cost,(String)row.get("lot"),"完工放行 "+job);
                }
                db.update("UPDATE erp_ops_job SET passed=passed+?,scrapped=scrapped+?,state=? WHERE id=?",passed,scrap,"CLOSED".equals(next)?"DONE":"INSPECT",job);
            }
        });
    }
}
