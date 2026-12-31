package com.chennian.storytelling.admin.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.admin.accounting.Reconciliation;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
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
    private final BusinessInputs inputs;
    private final Reconciliation reconciliation;
    private final BusinessExecution execution;
    public record Request(UUID id,String name,int horizon,Shock parameters){}
    private long user(){return SecurityUtils.getUserId();}
    private Map<String,Result> compare(Snapshot snapshot,int horizon,Shock shock){
        return Map.of("baseline",run(snapshot,horizon,Shock.BASE),"stress",run(snapshot,horizon,shock));
    }
    @GetMapping({"/insights/overview","/insights/cash-forecast","/insights/profitability"})
    public ServerResponseEntity<?> overview(@RequestParam(defaultValue="30") int horizon){
        var s=inputs.freeze(db.queryForObject("SELECT CURRENT_DATE",String.class));
        return success(run(s,horizon,Shock.BASE));
    }
    @GetMapping("/insights/shortages")
    public ServerResponseEntity<?> currentGaps(@RequestParam(defaultValue="30") int horizon,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="100") int size){
        var s=inputs.freeze(db.queryForObject("SELECT CURRENT_DATE",String.class));
        return success(analyze(s,horizon,Shock.BASE).page(page,size));
    }
    @GetMapping("/scenarios/business/{id}/shortages")
    public ServerResponseEntity<?> gaps(@PathVariable UUID id,@RequestParam(defaultValue="baseline") String scenario,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="100") int size)throws Exception{
        var row=get(id,false);
        var shock=switch(scenario){
            case "baseline" -> Shock.BASE;
            case "stress" -> json.readValue(row.get("parameters").toString(),Shock.class);
            default -> throw new ServiceException("请选择基线或压力情景");
        };
        var frozen=json.readValue(row.get("snapshot").toString(),Snapshot.class);
        return success(analyze(frozen,(int)row.get("horizon"),shock).page(page,size));
    }
    @GetMapping("/scenarios/business")
    public ServerResponseEntity<?> list(){return success(db.queryForList("SELECT id,name,cutoff,horizon FROM erp_business_scenario WHERE owner_id=? ORDER BY cutoff DESC LIMIT 100",user()));}
    @PostMapping("/scenarios/business")
    public ServerResponseEntity<?> create(@RequestBody Request r)throws Exception{
        if(r.id==null||r.name==null||r.name.isBlank()||r.name.length()>80||r.parameters==null)throw new ServiceException("请填写推演名称与参数");
        var time=db.queryForObject("SELECT NOW(3)",LocalDateTime.class);
        var s=inputs.freeze(time.toLocalDate().toString());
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
        int horizon=(int)r.get("horizon");
        var start=LocalDateTime.parse(r.get("cutoff").toString().replace(' ','T'));
        var now=db.queryForObject("SELECT NOW(3)",LocalDateTime.class);
        var window=BusinessExecution.Window.of(start,now,horizon);
        var actual=db.queryForMap("""
            SELECT COALESCE(SUM(IF(e.event_type='RETURN',-e.amount,e.amount)),0) revenue FROM erp_trade_entry e
            JOIN erp_trade_order o ON e.order_id=o.id WHERE o.kind='SALE' AND e.event_type IN ('RETURN','FULFILL')
            AND e.created_at>=? AND e.created_at<?
            """,window.from(),window.until());
        var expected=json.readTree(r.get("result").toString()).path("baseline").path("days").get(window.day()-1);
        actual.put("day",window.day());actual.put("partial",window.partial());
        actual.put("expected",expected);actual.put("from",window.from());actual.put("asOf",now);
        actual.put("until",window.partial()?now:window.until());
        if(s.cash()!=null){
            var cash=reconciliation.cashReview(s.cash(),expected.path("cash").decimalValue(),window.from(),window.until());
            actual.put("cash",cash.actual());actual.put("cashDifference",cash.difference());
        }
        var access=new BusinessExecution.Access(StpUtil.hasPermission("erp:mfg:plan"),
                StpUtil.hasPermission("erp:purchase:list"),StpUtil.hasPermission("erp:sales:list"));
        var shock=json.readValue(r.get("parameters").toString(),Shock.class);
        actual.put("execution",execution.review(s,shock,horizon,window,access));
        return success(actual);
    }
}
