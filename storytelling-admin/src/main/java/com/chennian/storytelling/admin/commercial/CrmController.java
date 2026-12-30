package com.chennian.storytelling.admin.commercial;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static com.chennian.storytelling.admin.commercial.Commercial.*;
import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@Profile({"acceptance","business"})
@RequestMapping("/erp/crm")
@RequiredArgsConstructor
@Transactional
public class CrmController {
    private final JdbcTemplate db;
    public record Lead(UUID id,String company,String contact,String phone,String source,
                       BigDecimal expected,LocalDate followOn,boolean pool) {}
    public record Action(String note,Long ownerId,Long customerId,LocalDate followOn) {}
    public record Contact(String name,String phone,String job) {}

    private static final String OWNERS="""
            SELECT DISTINCT u.user_id id,COALESCE(u.nick_name,u.user_name) name FROM sys_user u
            LEFT JOIN sys_user_role ur ON ur.user_id=u.user_id AND ur.enabled=1
             AND (ur.effective_date IS NULL OR ur.effective_date<=NOW())
             AND (ur.expiry_date IS NULL OR ur.expiry_date>NOW())
            LEFT JOIN sys_role r ON r.role_id=ur.role_id AND r.status='0' AND r.del_flag='0'
            LEFT JOIN sys_role_menu rm ON rm.role_id=r.role_id
            LEFT JOIN sys_menu m ON m.id=rm.menu_id AND m.status=1 AND m.deleted=0
            WHERE u.status=0 AND u.del_flag=0 AND (u.user_id=1 OR m.permission='erp:crm:edit')
            """;

    @GetMapping("/leads")
    @SaCheckPermission("erp:crm:list")
    public ServerResponseEntity<?> leads(@RequestParam(defaultValue="") String keyword,
            @RequestParam(defaultValue="") String scope,@RequestParam(defaultValue="") String stage,
            @RequestParam(defaultValue="1") int current) {
        var term="%"+text(keyword,100)+"%";
        var where="""
                FROM erp_crm_lead l LEFT JOIN sys_user u ON u.user_id=l.owner_id
                WHERE (l.company LIKE ? OR l.contact LIKE ? OR l.phone LIKE ?)
                """;
        List<Object> params=new ArrayList<>(List.of(term,term,term));
        switch(scope) {
            case "MINE" -> { where+=" AND l.owner_id=?"; params.add(actor()); }
            case "POOL" -> where+=" AND l.owner_id IS NULL";
            case "LATE" -> where+=" AND l.follow_on<CURRENT_DATE AND l.stage NOT IN ('WON','LOST')";
            case "" -> {}
            default -> check(false,"未知筛选条件");
        }
        var funnel=db.queryForList("SELECT l.stage, COUNT(*) count, SUM(l.expected) amount "+where+" GROUP BY l.stage",params.toArray());
        if (!stage.isBlank()) { where+=" AND l.stage=?"; params.add(stage); }
        var total=db.queryForObject("SELECT COUNT(*) "+where,Long.class,params.toArray());
        var rows=db.queryForList("""
                SELECT l.id,l.company,l.contact,l.phone,l.source,l.stage,l.customer_id customerId,
                       l.expected,CAST(l.follow_on AS CHAR) followOn,l.owner_id ownerId,u.nick_name owner,
                       COALESCE(l.follow_on<CURRENT_DATE AND l.stage NOT IN ('WON','LOST'),0) overdue
                """+where+" ORDER BY overdue DESC,l.updated_at DESC,l.id LIMIT 20 OFFSET "+Math.max(0L,((long)current-1)*20),
                params.toArray());
        return success(Map.of("records",rows,"total",total,"funnel",funnel,"me",actor(),"today",today(db)));
    }

    @GetMapping("/leads/{id}")
    @SaCheckPermission("erp:crm:list")
    public ServerResponseEntity<?> detail(@PathVariable UUID id) {
        var lead=single(db.queryForList("SELECT customer_id customerId,company,phone FROM erp_crm_lead WHERE id=?",id.toString()));
        var data=new LinkedHashMap<String,Object>();
        data.put("history",db.queryForList("""
                SELECT a.event_type event,a.note,CAST(a.created_at AS CHAR) createdAt,
                       CAST(a.follow_on AS CHAR) followOn,u.nick_name actor
                FROM erp_crm_activity a LEFT JOIN sys_user u ON u.user_id=a.actor_id
                WHERE a.lead_id=? ORDER BY a.id DESC
                """,id.toString()));
        data.put("contacts",db.queryForList("SELECT name,phone,job FROM erp_crm_contact WHERE customer_id=? ORDER BY id",lead.get("customerId")));
        if (StpUtil.hasPermission("erp:crm:edit")) {
            data.put("owners",db.queryForList(OWNERS+" ORDER BY id"));
            data.put("matches",db.queryForList("""
                    SELECT customer_id id,customer_name name,customer_code code FROM erp_customer
                    WHERE status=1 AND (customer_name=? OR contact_phone=?) ORDER BY customer_id
                    """,lead.get("company"),lead.get("phone")));
        }
        return success(data);
    }

    @PostMapping("/leads")
    @SaCheckPermission({"erp:crm:list","erp:crm:edit"})
    public ServerResponseEntity<?> create(@RequestBody Lead input) {
        check(input.id!=null,"缺少线索编号");
        var tel=phone(input.phone);
        var amount=Objects.requireNonNullElse(input.expected,BigDecimal.ZERO);
        money(amount);
        var id=input.id.toString();
        check(db.queryForObject("SELECT COUNT(*) FROM erp_crm_lead WHERE phone=? OR id=?",Integer.class,tel,id)==0,
                "联系电话或线索编号已存在，请搜索原线索");
        db.update("""
                INSERT INTO erp_crm_lead(id,company,contact,phone,source,owner_id,expected,follow_on)
                VALUES(?,?,?,?,?,?,?,?)
                """,id,required(input.company,200),required(input.contact,100),tel,
                required(input.source,60),input.pool?null:actor(),amount,input.followOn);
        activity(db,id,"CREATE",input.pool?"录入公海":"新建线索",input.followOn);
        return success(id);
    }

    @PostMapping("/leads/{id}/{action:claim|release|transfer|convert|follow|lose}")
    @SaCheckPermission({"erp:crm:list","erp:crm:edit"})
    public ServerResponseEntity<?> change(@PathVariable UUID id,@PathVariable String action,@RequestBody Action input) {
        String key=id.toString();
        var lead=single(db.queryForList("SELECT * FROM erp_crm_lead WHERE id=? FOR UPDATE",key));
        var owner=(Long)lead.get("owner_id");
        check(!Set.of("LOST","WON").contains(lead.get("stage")),"已关闭的商机不可变更");
        if (action.equals("claim")) {
            check(owner==null,"已被领取，请刷新");
            db.update("UPDATE erp_crm_lead SET owner_id=? WHERE id=?",actor(),key);
            activity(db,key,"CLAIM","领取公海线索",null);
            return success(key);
        }
        check(Objects.equals(owner,actor()) || StpUtil.hasPermission("*:*:*"),"仅负责人可以操作");
        String note=text(input.note,500);
        switch (action) {
            case "release" -> {
                check(owner!=null,"已在公海中");
                db.update("UPDATE erp_crm_lead SET owner_id=NULL WHERE id=?",key);
                activity(db,key,"RELEASE","退回公海："+required(note,300),null);
            }
            case "transfer" -> {
                check(input.ownerId!=null && !input.ownerId.equals(owner),"请指定其他负责人");
                var target=single(db.queryForList(OWNERS+" AND u.user_id=?",input.ownerId));
                db.update("UPDATE erp_crm_lead SET owner_id=? WHERE id=?",input.ownerId,key);
                activity(db,key,"TRANSFER","转交给 "+target.get("name")+"："+required(note,300),null);
            }
            case "lose" -> {
                db.update("UPDATE erp_crm_lead SET stage='LOST',follow_on=NULL WHERE id=?",key);
                activity(db,key,"LOST","商机关闭："+required(note,300),null);
            }
            case "follow" -> {
                var content=required(note,500);
                db.update("UPDATE erp_crm_lead SET follow_on=? WHERE id=?",input.followOn,key);
                activity(db,key,"FOLLOW",content,input.followOn);
                if (lead.get("customer_id")!=null) {
                    db.update("""
                            INSERT INTO erp_customer_followup(customer_id,followup_type,followup_content,
                                    followup_person,next_followup_time,create_by)
                            VALUES(?,'1',?,?,?,?)
                            """,lead.get("customer_id"),content,SecurityUtils.getUserName(),input.followOn,SecurityUtils.getUserName());
                }
            }
            case "convert" -> {
                check("LEAD".equals(lead.get("stage")) && owner!=null,"只能转换已领取的新线索");
                Long customer=input.customerId;
                if (customer==null) {
                    StpUtil.checkPermission("erp:customer:add");
                    check(db.queryForObject("SELECT COUNT(*) FROM erp_customer WHERE customer_name=? OR contact_phone=?",
                            Integer.class,lead.get("company"),lead.get("phone"))==0,"已有匹配客户，请选用已有档案");
                    String code=no("KH",id);
                    db.update("""
                            INSERT INTO erp_customer(customer_code,customer_name,contact_person,contact_phone,customer_type,create_by)
                            VALUES(?,?,?,?,'2',?)
                            """,code,lead.get("company"),lead.get("contact"),lead.get("phone"),SecurityUtils.getUserName());
                    customer=db.queryForObject("SELECT customer_id FROM erp_customer WHERE customer_code=?",Long.class,code);
                } else {
                    StpUtil.checkPermission("erp:customer:list");
                    lockCustomer(db,customer);
                }
                db.update("""
                        INSERT INTO erp_crm_contact(customer_id,name,phone,job) VALUES(?,?,?,'主要联系人')
                        ON DUPLICATE KEY UPDATE id=id
                        """,customer,lead.get("contact"),lead.get("phone"));
                db.update("UPDATE erp_crm_lead SET stage='OPPORTUNITY',customer_id=? WHERE id=?",customer,key);
                activity(db,key,"CONVERT","转为商机，客户档案 #"+customer,null);
                return success(customer);
            }
            default -> throw new IllegalArgumentException(action);
        }
        return success(key);
    }

    @PostMapping("/leads/{id}/contacts")
    @SaCheckPermission({"erp:crm:list","erp:crm:edit"})
    public ServerResponseEntity<?> addContact(@PathVariable UUID id,@RequestBody Contact input) {
        var lead=single(db.queryForList("SELECT owner_id,customer_id FROM erp_crm_lead WHERE id=? FOR UPDATE",id.toString()));
        check(lead.get("customer_id")!=null && (Objects.equals(lead.get("owner_id"),actor()) || StpUtil.hasPermission("*:*:*")),
                "请由负责人先完成客户转换");
        long customer=number(lead,"customer_id");
        lockCustomer(db,customer);
        String tel=phone(input.phone);
        check(db.queryForObject("SELECT COUNT(*) FROM erp_crm_contact WHERE customer_id=? AND phone=?",Integer.class,customer,tel)==0,
                "该客户已有相同联系电话");
        db.update("INSERT INTO erp_crm_contact(customer_id,name,phone,job) VALUES(?,?,?,?)",
                customer,required(input.name,100),tel,text(input.job,60));
        activity(db,id.toString(),"CONTACT","添加联系人："+input.name,null);
        return success(id);
    }
}
