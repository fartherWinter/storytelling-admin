package com.chennian.storytelling.admin.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@RequestMapping("/erp")
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@SaCheckPermission("erp:desk:view")
public class BusinessDeskController {
    private final JdbcTemplate db;
    private long user(){return SecurityUtils.getUserId();}
    @GetMapping({"/workbench/overview","/workbench/queues"})
    public ServerResponseEntity<?> dashboard(){
        var data=new LinkedHashMap<String,Object>();
        data.put("unread",db.queryForObject("SELECT COUNT(*) FROM erp_notification WHERE user_id=? AND read_at IS NULL",Long.class,user()));
        if(StpUtil.hasPermission("erp:wms:pick"))data.put("picking",db.queryForObject("SELECT COUNT(*) FROM erp_stock_reservation WHERE remaining>0",Long.class));
        if(StpUtil.hasPermission("erp:qms:view")) {
            var quality = db.queryForObject("SELECT COUNT(*) FROM erp_ops_inspection WHERE qty>passed+scrapped",Long.class);
            data.put("quality",quality);
            var summary = new LinkedHashMap<String,Object>();
            summary.put("pending",quality);
            summary.put("quarantine",db.queryForObject("SELECT COUNT(*) FROM erp_ops_inspection WHERE state='QUARANTINE'",Long.class));
            summary.put("inspectJobs",db.queryForObject("SELECT COUNT(DISTINCT job_id) FROM erp_ops_inspection WHERE job_id IS NOT NULL AND qty>passed+scrapped",Long.class));
            data.put("qualitySummary",summary);
            data.put("qualityItems",db.queryForList("""
                SELECT CAST(i.id AS CHAR) id,'QUALITY' kind,
                       COALESCE(i.lot,i.id) document,p.product_name product,
                       i.qty-i.passed-i.scrapped quantity,i.state,
                       CONCAT('/qms/inspections?keyword=',COALESCE(i.lot,i.id)) route
                FROM erp_ops_inspection i JOIN erp_product p ON p.product_id=i.product_id
                WHERE i.qty>i.passed+i.scrapped ORDER BY i.created_at LIMIT 20
                """));
        }
        if(StpUtil.hasPermission("erp:mfg:jobs"))data.put("jobs",db.queryForObject("SELECT COUNT(*) FROM erp_ops_job WHERE state<>'CANCELLED' AND qty>passed+scrapped",Long.class));
        if(StpUtil.hasPermission("erp:maintenance:view"))data.put("repairs",db.queryForObject("SELECT COUNT(*) FROM erp_ops_repair WHERE ended IS NULL",Long.class));
        if(StpUtil.hasPermission("erp:charges:review"))data.put("expenses",db.queryForObject("SELECT COUNT(*) FROM erp_ops_charge WHERE state='PENDING' AND owner_id<>?",Long.class,user()));
        boolean costVisible = StpUtil.hasPermission("erp:accounting:cost");
        boolean settlementVisible = StpUtil.hasPermission("erp:settlement:list");
        if(costVisible || settlementVisible) {
            var cost = new LinkedHashMap<String,Object>();
            var pendingInventory = costVisible ? db.queryForObject("""
                SELECT COUNT(*) FROM erp_inventory_log i
                LEFT JOIN erp_fin_source s ON s.source=CONCAT('I:',i.id)
                WHERE s.source IS NULL
                """,Long.class) : 0L;
            var pendingCash = settlementVisible ? db.queryForObject("""
                SELECT COUNT(*) FROM erp_trade_entry e
                LEFT JOIN erp_fin_source s ON s.source=CONCAT('T:',e.id)
                WHERE s.source IS NULL AND e.event_type IN ('SETTLE','REFUND')
                """,Long.class) : 0L;
            var pendingJobs = costVisible ? db.queryForObject("""
                SELECT COUNT(*) FROM erp_ops_job j
                LEFT JOIN erp_fin_source s ON s.source=CONCAT('WIP:',j.id)
                WHERE j.state='DONE' AND s.source IS NULL
                """,Long.class) : 0L;
            var mismatches = costVisible ? db.queryForObject("""
                SELECT COUNT(*) FROM erp_fin_cost c
                JOIN erp_fin_source s ON s.source=CONCAT('I:',c.log_id)
                LEFT JOIN erp_fin_voucher v ON v.source=CONCAT('I:',c.log_id)
                WHERE v.id IS NULL
                """,Long.class) : 0L;
            cost.put("pendingInventory",pendingInventory);
            cost.put("pendingCash",pendingCash);
            cost.put("pendingJobs",pendingJobs);
            cost.put("mismatches",mismatches);
            data.put("costSummary",cost);
            if(costVisible) data.put("costItems",db.queryForList("""
                SELECT CAST(i.id AS CHAR) id,'COST' kind,i.document_number document,
                       i.product_name product,ABS(i.change_quantity) quantity,
                       'PENDING' state,'/accounting/cost' route
                FROM erp_inventory_log i
                LEFT JOIN erp_fin_source s ON s.source=CONCAT('I:',i.id)
                WHERE s.source IS NULL ORDER BY i.id LIMIT 20
                """));
        }
        long unresolved = 0;
        if(StpUtil.hasPermission("erp:qms:view")) {
            unresolved += db.queryForObject("SELECT COUNT(*) FROM erp_ops_inspection WHERE qty>passed+scrapped",Long.class);
        }
        if(costVisible) {
            unresolved += db.queryForObject("""
                SELECT COUNT(*) FROM erp_inventory_log i
                LEFT JOIN erp_fin_source s ON s.source=CONCAT('I:',i.id) WHERE s.source IS NULL
                """,Long.class);
        }
        data.put("traceSummary",Map.of("unresolved",unresolved));
        var workItems = new ArrayList<Map<String,Object>>();
        if(data.get("qualityItems") instanceof List<?> rows) rows.forEach(r -> workItems.add((Map<String,Object>)r));
        if(data.get("costItems") instanceof List<?> rows) rows.forEach(r -> workItems.add((Map<String,Object>)r));
        data.put("workItems",workItems.stream().limit(40).toList());
        return success(data);
    }
    @GetMapping("/workbench/favorites")
    public ServerResponseEntity<?> favorites(){
        return success(db.queryForList("SELECT p.path FROM erp_user_preference u, JSON_TABLE(u.favorites, '$[*]' COLUMNS(path VARCHAR(100) PATH '$')) p WHERE u.user_id=?",String.class,user()));
    }
    @PostMapping("/workbench/favorites")
    public ServerResponseEntity<?> save(@RequestBody List<String> paths)throws Exception{
        if(paths.size()>50 || paths.stream().anyMatch(p->p==null||!p.matches("/[a-zA-Z0-9/-]{1,99}")||p.contains("//")))
            throw new com.chennian.storytelling.common.exception.ServiceException("请检查收藏路径");
        db.update("INSERT INTO erp_user_preference(user_id,favorites) VALUES(?,?) ON DUPLICATE KEY UPDATE favorites=VALUES(favorites)",user(),new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(new LinkedHashSet<>(paths)));
        return success(true);
    }
    @GetMapping("/search")
    public ServerResponseEntity<?> search(@RequestParam(defaultValue="") String keyword,@RequestParam(defaultValue="false") boolean mine){
        var records=new ArrayList<Map<String,Object>>();
        String q="%"+keyword.strip()+"%";
        for(String kind:List.of("SALE","PURCHASE")){
            boolean sale=kind.equals("SALE");
            if(!StpUtil.hasPermission(sale?"erp:sales:list":"erp:purchase:list"))continue;
            records.addAll(db.queryForList("""
                SELECT order_no code,partner_name title,state,CONCAT(?,id) path,created_at createdAt,
                (SELECT GROUP_CONCAT(target_no) FROM erp_document_link WHERE source_no=o.order_no) related
                FROM erp_trade_order o WHERE kind=? AND (?=0 OR owner_id=?) AND (order_no LIKE ? OR partner_name LIKE ?
                OR EXISTS(SELECT 1 FROM erp_document_link WHERE source_no=o.order_no AND target_no LIKE ?)) ORDER BY created_at DESC LIMIT 50
                """,sale?"/trade/sales?orderId=":"/trade/purchases?orderId=",kind,mine,user(),q,q,q));
        }
        if(StpUtil.hasPermission("erp:inventory:transfer"))records.addAll(db.queryForList("""
            SELECT t.business_no code,p.product_name title,t.state,CONCAT('/erp/chronos?tab=plans&keyword=',t.business_no) path,t.created_at createdAt
            FROM erp_transfer_plan t JOIN erp_product p ON p.product_id=t.product_id WHERE t.owner_id=? AND (t.business_no LIKE ? OR p.product_name LIKE ?)
            ORDER BY t.created_at DESC LIMIT 50
            """,user(),q,q));
        return success(records);
    }
    @GetMapping("/notifications")
    public ServerResponseEntity<?> inbox(){return success(db.queryForList("SELECT id,title,path,read_at readAt,created_at createdAt FROM erp_notification WHERE user_id=? ORDER BY id DESC LIMIT 100",user()));}
    @PostMapping("/notifications/{id}/read")
    public ServerResponseEntity<?> read(@PathVariable long id){return success(db.update("UPDATE erp_notification SET read_at=COALESCE(read_at,NOW()) WHERE id=? AND user_id=?",id,user()));}
    @GetMapping("/workbench/audit")
    public ServerResponseEntity<?> audit(){return success(db.queryForList("SELECT action,reference_no referenceNo,created_at createdAt FROM erp_operation_audit WHERE actor_id=? ORDER BY id DESC LIMIT 100",user()));}
}
