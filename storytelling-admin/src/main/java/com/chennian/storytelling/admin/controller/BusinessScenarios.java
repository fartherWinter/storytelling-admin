package com.chennian.storytelling.admin.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import static com.chennian.storytelling.admin.controller.BusinessProjection.*;
import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@RequestMapping("/erp")
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@SaCheckPermission("erp:insights:view")
@Transactional(rollbackFor=Exception.class)
public class BusinessScenarios {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    public record Request(UUID id,String name,int horizon,Shock parameters){}
    private long user(){return SecurityUtils.getUserId();}
    private BigDecimal cash(){
        return db.queryForObject("""
            SELECT IF((SELECT opened_at FROM erp_fin_book WHERE id=1) IS NULL,NULL,COALESCE(SUM(l.debit-l.credit),0))
            FROM erp_fin_line l JOIN erp_fin_voucher v ON v.id=l.voucher_id JOIN erp_fin_account a ON a.code=l.account
            WHERE v.status='POSTED' AND a.category='CASH'
            """,BigDecimal.class);
    }
    private Snapshot freeze(String date){
        Map<String,Long> stock=new HashMap<>();
        db.query("SELECT CONCAT(product_id,':',warehouse_id), available_quantity FROM erp_inventory",rs->{stock.put(rs.getString(1),rs.getLong(2));});
        var flows=db.query("""
            SELECT DATEDIFF(due_on,?), IF(kind='SALE',posted-settled,settled-posted)
            FROM erp_trade_order WHERE posted<>settled ORDER BY order_no
            """,(rs,n)->new Flow(rs.getInt(1),rs.getBigDecimal(2)),date);
        var items=db.query("""
            SELECT CONCAT(l.product_id,':',l.warehouse_id),o.order_no,o.kind,DATEDIFF(o.delivery_on,?),DATEDIFF(o.due_on,?),
            l.quantity-l.fulfilled,COALESCE((SELECT SUM(remaining) FROM erp_stock_reservation r WHERE r.line_id=l.id),0),
            l.price,COALESCE(s.valuation/NULLIF(s.quantity,0),p.purchase_price)
            FROM erp_trade_line l JOIN erp_trade_order o ON l.order_id=o.id AND l.revision=o.revision
            JOIN erp_product p ON p.product_id=l.product_id LEFT JOIN erp_fin_stock s ON s.product_id=l.product_id AND s.warehouse_id=l.warehouse_id
            WHERE o.state IN ('APPROVED','PARTIAL') AND l.quantity>l.fulfilled
            UNION ALL SELECT CONCAT(b.product_id,':',j.warehouse_id),j.id,'MAKE',DATEDIFF(j.due,?),0,j.qty-j.passed-j.scrapped,0,0,0
            FROM erp_ops_job j JOIN erp_ops_bom b ON b.id=j.bom_id WHERE j.state<>'CANCELLED' AND j.qty>j.passed+j.scrapped
            UNION ALL SELECT CONCAT(n.product_id,':',j.warehouse_id),j.id,'NEED',DATEDIFF(j.due,?),0,n.qty-n.issued,0,0,0
            FROM erp_ops_need n JOIN erp_ops_job j ON j.id=n.job_id WHERE j.state<>'CANCELLED' AND j.qty>j.passed+j.scrapped AND n.qty>n.issued
            ORDER BY 4,2,1
            """,(rs,n)->new Item(rs.getString(1),rs.getString(2),rs.getString(3),rs.getInt(4),rs.getInt(5),rs.getLong(6),rs.getLong(7),rs.getBigDecimal(8),rs.getBigDecimal(9)),date,date,date,date);
        return new Snapshot(date,cash(),stock,flows,items);
    }
    private Map<String,Result> compare(Snapshot snapshot,int horizon,Shock shock){
        return Map.of("baseline",run(snapshot,horizon,Shock.BASE),"stress",run(snapshot,horizon,shock));
    }
    @GetMapping({"/insights/overview","/insights/cash-forecast","/insights/profitability"})
    public ServerResponseEntity<?> overview(@RequestParam(defaultValue="30") int horizon){
        var s=freeze(db.queryForObject("SELECT CURRENT_DATE",String.class));
        return success(run(s,horizon,Shock.BASE));
    }
    @GetMapping("/scenarios/business")
    public ServerResponseEntity<?> list(){return success(db.queryForList("SELECT id,name,cutoff,horizon FROM erp_business_scenario WHERE owner_id=? ORDER BY cutoff DESC LIMIT 100",user()));}
    @PostMapping("/scenarios/business")
    public ServerResponseEntity<?> create(@RequestBody Request r)throws Exception{
        if(r.id==null||r.name==null||r.name.isBlank()||r.name.length()>80||r.parameters==null)throw new ServiceException("请填写推演名称与参数");
        var time=db.queryForObject("SELECT NOW(3)",LocalDateTime.class);
        var s=freeze(time.toLocalDate().toString());
        var result=compare(s,r.horizon,r.parameters);
        db.update("""
            INSERT INTO erp_business_scenario(id,owner_id,name,horizon,parameters,snapshot,result,cutoff) VALUES(?,?,?,?,?,?,?,?)
            ON DUPLICATE KEY UPDATE id=id
            """,r.id.toString(),user(),r.name,r.horizon,json.writeValueAsString(r.parameters),json.writeValueAsString(s),json.writeValueAsString(result),time);
        var row=get(r.id,true);
        if(!r.name.equals(row.get("name"))||r.horizon!=(int)row.get("horizon")||!r.parameters.equals(json.readValue(row.get("parameters").toString(),Shock.class)))throw new ServiceException("推演编号已使用");
        return success(r.id);
    }
    private Map<String,Object> get(UUID id,boolean lock){
        var rows=db.queryForList("SELECT * FROM erp_business_scenario WHERE id=? AND owner_id=?"+(lock?" FOR UPDATE":""),id.toString(),user());
        if(rows.isEmpty())throw new ServiceException("找不到该推演");
        return rows.getFirst();
    }
    @PostMapping("/scenarios/business/{id}/run")
    public ServerResponseEntity<?> replay(@PathVariable UUID id)throws Exception{
        var r=get(id,false);
        return success(compare(json.readValue(r.get("snapshot").toString(),Snapshot.class),(int)r.get("horizon"),json.readValue(r.get("parameters").toString(),Shock.class)));
    }
    @GetMapping({"/scenarios/business/{id}","/scenarios/business/{id}/compare"})
    public ServerResponseEntity<?> detail(@PathVariable UUID id)throws Exception{
        var r=get(id,false);
        r.remove("owner_id");r.remove("snapshot");
        for(String k:List.of("parameters","result"))r.put(k,json.readTree(r.get(k).toString()));
        return success(r);
    }
    @GetMapping("/scenarios/business/{id}/review")
    public ServerResponseEntity<?> review(@PathVariable UUID id)throws Exception{
        var r=get(id,false);
        var s=json.readValue(r.get("snapshot").toString(),Snapshot.class);
        int elapsed=db.queryForObject("SELECT DATEDIFF(CURRENT_DATE,?)",Integer.class,s.date());
        int day=Math.min((int)r.get("horizon"),elapsed+1);
        var actual=db.queryForMap("""
            SELECT COALESCE(SUM(IF(e.event_type='RETURN',-e.amount,e.amount)),0) revenue FROM erp_trade_entry e
            JOIN erp_trade_order o ON e.order_id=o.id WHERE o.kind='SALE' AND e.event_type IN ('RETURN','FULFILL')
            AND e.created_at>=? AND e.created_at<DATE_ADD(?,INTERVAL ? DAY)
            """,r.get("cutoff"),s.date(),day);
        actual.put("day",day);actual.put("partial",elapsed<day);
        actual.put("expected",json.readTree(r.get("result").toString()).path("baseline").path("days").get(day-1));
        if(s.cash()!=null)actual.put("cash",s.cash().add(db.queryForObject("""
            SELECT COALESCE(SUM(l.debit-l.credit),0) FROM erp_fin_line l JOIN erp_fin_voucher v ON v.id=l.voucher_id
            JOIN erp_fin_account a ON a.code=l.account WHERE v.status='POSTED' AND a.category='CASH'
            AND v.posted_at>=? AND v.posted_at<DATE_ADD(?,INTERVAL ? DAY)
            """,BigDecimal.class,r.get("cutoff"),s.date(),day)));
        return success(actual);
    }
}
