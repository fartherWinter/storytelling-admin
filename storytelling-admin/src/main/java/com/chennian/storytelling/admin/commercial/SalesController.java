package com.chennian.storytelling.admin.commercial;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.chennian.storytelling.admin.trade.TradeOrders;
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
@RequestMapping("/erp")
@RequiredArgsConstructor
@Transactional
public class SalesController {
    private final JdbcTemplate db;
    private final TradeOrders orders;
    public record Price(long customerId,long productId,LocalDate startsOn,LocalDate endsOn,BigDecimal price) {}
    public record Quote(UUID leadId,int revision,long productId,long warehouseId,int quantity,
                        BigDecimal price,LocalDate startsOn,LocalDate endsOn,String note) {}
    public record Payment(LocalDate dueOn,BigDecimal amount) {}
    public record Contract(UUID id,UUID leadId,int revision,LocalDate deliveryOn,List<Payment> plan,boolean direct) {}
    public record Release(UUID id,int quantity) {}
    public record Credit(BigDecimal amount) {}
    private record Signed(long customer,long owner,String no,long product,long warehouse,int quantity,BigDecimal price,
                          LocalDate delivery,LocalDate due) {}

    private static final String QUOTES="""
            SELECT q.lead_id leadId,q.revision,l.owner_id ownerId,l.stage,l.customer_id customerId,
                   c.customer_name customerName,q.product_id productId,p.product_name productName,
                   q.warehouse_id warehouseId,w.warehouse_name warehouseName,q.quantity,q.price,
                   CAST(q.starts_on AS CHAR) startsOn,CAST(q.ends_on AS CHAR) endsOn,q.note,
                   q.quantity*q.price total,(CURRENT_DATE BETWEEN q.starts_on AND q.ends_on) valid,
                   CAST(q.created_at AS CHAR) createdAt
            FROM erp_quotation q JOIN erp_crm_lead l ON l.id=q.lead_id
            JOIN erp_customer c ON c.customer_id=l.customer_id JOIN erp_product p ON p.product_id=q.product_id
            JOIN erp_warehouse w ON w.id=q.warehouse_id
            """;

    @SaCheckPermission("erp:quote:list")
    @GetMapping("/crm/quotations")
    public ServerResponseEntity<?> quotes(@RequestParam(defaultValue="") String keyword,
                                           @RequestParam(defaultValue="1") int current) {
        var term="%"+text(keyword,100)+"%";
        var where="""
                WHERE (c.customer_name LIKE ? OR p.product_name LIKE ? OR p.product_code LIKE ?)
                  AND q.revision=(SELECT MAX(r.revision) FROM erp_quotation r WHERE r.lead_id=q.lead_id)
                """;
        var total=db.queryForObject("SELECT COUNT(*) FROM ("+QUOTES+where+") t",Long.class,term,term,term);
        var rows=db.queryForList(QUOTES+where+" ORDER BY q.created_at DESC,q.lead_id LIMIT 20 OFFSET "+
                Math.max(0L,((long)current-1)*20),term,term,term);
        return success(Map.of("records",rows,"total",total,"today",today(db),"me",actor()));
    }

    @SaCheckPermission("erp:quote:list")
    @GetMapping("/crm/quotations/{leadId}")
    public ServerResponseEntity<?> versions(@PathVariable UUID leadId) {
        return success(db.queryForList(QUOTES+" WHERE q.lead_id=? ORDER BY q.revision DESC",leadId.toString()));
    }

    @SaCheckPermission("erp:quote:list")
    @GetMapping("/crm/opportunities")
    public ServerResponseEntity<?> opportunities(@RequestParam(defaultValue="") String keyword,
                                                 @RequestParam(required=false) UUID leadId) {
        var term="%"+text(keyword,100)+"%";
        return success(db.queryForList("""
                SELECT l.id,l.contact,l.customer_id customerId,c.customer_name customerName,l.company
                FROM erp_crm_lead l JOIN erp_customer c ON c.customer_id=l.customer_id
                WHERE l.stage='OPPORTUNITY' AND c.status=1 AND (l.owner_id=? OR ?)
                  AND (l.company LIKE ? OR c.customer_name LIKE ? OR l.contact LIKE ? OR l.id=?)
                ORDER BY l.id=? DESC,l.updated_at DESC LIMIT 80
                """,actor(),StpUtil.hasPermission("*:*:*"),term,term,term,Objects.toString(leadId,""),Objects.toString(leadId,"")));
    }

    @SaCheckPermission("erp:quote:list")
    @GetMapping("/crm/prices")
    public ServerResponseEntity<?> prices(@RequestParam(required=false) Long customerId,
            @RequestParam(required=false) Long productId,@RequestParam(defaultValue="") String keyword) {
        var term="%"+text(keyword,100)+"%";
        return success(db.queryForList("""
                SELECT x.id,x.customer_id customerId,c.customer_name customerName,x.product_id productId,
                       p.product_name productName,x.price,CAST(x.starts_on AS CHAR) startsOn,CAST(x.ends_on AS CHAR) endsOn,
                       (CURRENT_DATE BETWEEN x.starts_on AND x.ends_on) valid
                FROM erp_customer_price x JOIN erp_customer c ON c.customer_id=x.customer_id
                JOIN erp_product p ON p.product_id=x.product_id
                WHERE (? IS NULL OR x.customer_id=?) AND (? IS NULL OR x.product_id=?)
                  AND (c.customer_name LIKE ? OR p.product_name LIKE ? OR p.product_code LIKE ?)
                ORDER BY valid DESC,x.id DESC LIMIT 100
                """,customerId,customerId,productId,productId,term,term,term));
    }

    @SaCheckPermission({"erp:quote:list","erp:quote:edit"})
    @PostMapping("/crm/prices")
    public ServerResponseEntity<?> price(@RequestBody Price p) {
        window(p.startsOn,p.endsOn);
        money(p.price);
        lockCustomer(db,p.customerId);
        check(db.queryForObject("""
                SELECT COUNT(*) FROM erp_customer_price WHERE customer_id=? AND product_id=?
                AND starts_on<=? AND ends_on>=?
                """,Integer.class,p.customerId,p.productId,p.endsOn,p.startsOn)==0,"同一客户商品的价格有效期重叠");
        check(db.update("""
                INSERT INTO erp_customer_price(customer_id,product_id,starts_on,ends_on,price,created_by)
                SELECT ?,product_id,?,?,?,? FROM erp_product WHERE product_id=? AND status=1
                """,p.customerId,p.startsOn,p.endsOn,p.price,actor(),p.productId)==1,"商品已停用");
        return success(p);
    }

    private static void window(LocalDate first,LocalDate last) {
        check(first!=null && last!=null && !last.isBefore(first),"请核对价格生效日与失效日");
    }

    private Map<String,Object> lockLead(UUID id,int revision) {
        check(id!=null,"请选择商机");
        var lead=single(db.queryForList("SELECT owner_id,customer_id,stage FROM erp_crm_lead WHERE id=? FOR UPDATE",id.toString()));
        check(Objects.equals(lead.get("owner_id"),actor()) || StpUtil.hasPermission("*:*:*"),"仅商机负责人可以操作");
        check((revision==0?"OPPORTUNITY":"QUOTED").equals(lead.get("stage")),"当前商机不可报价或签约");
        check(revision==db.queryForObject("SELECT COALESCE(MAX(revision),0) FROM erp_quotation WHERE lead_id=?",
                Integer.class,id.toString()),"报价版本已变化，请刷新");
        return lead;
    }

    @SaCheckPermission({"erp:quote:list","erp:quote:edit"})
    @PostMapping("/crm/quotations")
    public ServerResponseEntity<?> quote(@RequestBody Quote q) {
        window(q.startsOn,q.endsOn);
        check(q.quantity>0,"请填写正数数量");
        var lead=lockLead(q.leadId,q.revision);
        var customer=number(lead,"customer_id");
        lockCustomer(db,customer);
        var price=q.price;
        if (price==null) {
            price=single(db.queryForList("""
                    SELECT price FROM erp_customer_price WHERE customer_id=? AND product_id=?
                    AND ? BETWEEN starts_on AND ends_on
                    """,BigDecimal.class,customer,q.productId,q.startsOn));
        }
        money(price);
        var total=price.multiply(BigDecimal.valueOf(q.quantity));
        check(total.compareTo(new BigDecimal("1E18"))<0,"报价总额超出范围");
        check(db.update("""
                INSERT INTO erp_quotation(lead_id,revision,product_id,warehouse_id,quantity,price,starts_on,ends_on,note,created_by)
                SELECT ?,?,p.product_id,w.id,?,?,?,?,?,? FROM erp_product p JOIN erp_warehouse w ON w.id=?
                WHERE p.product_id=? AND p.status=1 AND w.status=1
                """,q.leadId.toString(),q.revision+1,q.quantity,price,q.startsOn,q.endsOn,text(q.note,300),actor(),
                q.warehouseId,q.productId)==1,"请核对商品与仓库");
        db.update("UPDATE erp_crm_lead SET stage='QUOTED',expected=? WHERE id=?",total,q.leadId.toString());
        activity(db,q.leadId.toString(),"QUOTE","报价 V"+(q.revision+1)+" · "+total.toPlainString()+" 元",null);
        return success(Map.of("leadId",q.leadId,"revision",q.revision+1,"total",total));
    }

    @SaCheckPermission({"erp:contract:list","erp:contract:edit","erp:quote:list"})
    @PostMapping("/trade/contracts")
    public ServerResponseEntity<?> sign(@RequestBody Contract input) {
        String contractNo=no("HT",input.id);
        check(input.revision>0 && input.deliveryOn!=null,"请指定报价版本和合同交期");
        var lead=lockLead(input.leadId,input.revision);
        lockCustomer(db,number(lead,"customer_id"));
        var quote=single(db.queryForList("""
                SELECT quantity,price FROM erp_quotation WHERE lead_id=? AND revision=?
                AND CURRENT_DATE BETWEEN starts_on AND ends_on
                """,input.leadId.toString(),input.revision));
        int quantity=(int)number(quote,"quantity");
        var total=((BigDecimal)quote.get("price")).multiply(BigDecimal.valueOf(quantity));
        validatePlan(input.plan,total);
        var key=input.id.toString();
        db.update("INSERT INTO erp_sale_contract(id,contract_no,lead_id,revision,delivery_on,created_by) VALUES(?,?,?,?,?,?)",
                key,contractNo,input.leadId.toString(),input.revision,input.deliveryOn,actor());
        for (var part:input.plan) {
            db.update("INSERT INTO erp_collection_plan(contract_id,due_on,amount) VALUES(?,?,?)",key,part.dueOn,part.amount);
        }
        db.update("UPDATE erp_crm_lead SET stage='WON',follow_on=NULL WHERE id=?",input.leadId.toString());
        activity(db,input.leadId.toString(),"WON","签订销售合同 "+contractNo,null);
        Map<String,Object> result=new LinkedHashMap<>(Map.of("id",key,"contractNo",contractNo,"total",total));
        if (input.direct) {
            StpUtil.checkPermission("erp:sales:list");
            StpUtil.checkPermission("erp:trade:edit");
            result.put("order",createOrder(key,new Release(UUID.randomUUID(),quantity)));
        }
        return success(result);
    }

    static void validatePlan(List<Payment> plan,BigDecimal total) {
        check(plan!=null && !plan.isEmpty() && plan.size()<=48,"请填写 1 至 48 期回款计划");
        var sum=BigDecimal.ZERO;
        var dates=new HashSet<LocalDate>();
        for (var part:plan) {
            check(part!=null && part.dueOn!=null && dates.add(part.dueOn),"每期回款请指定不同的日期");
            money(part.amount);
            check(part.amount.signum()>0 || total.signum()==0 && plan.size()==1,"每期回款金额必须大于零");
            sum=sum.add(part.amount);
        }
        check(sum.compareTo(total)==0,"各期回款金额之和必须等于合同金额");
    }

    private static final String ALLOCATION="""
            SELECT r.contract_id,SUM(IF(o.state='CLOSED',l.fulfilled,r.quantity)) allocated,
                   SUM(l.fulfilled) delivered,SUM(l.returned) returned,SUM(o.posted) posted,SUM(o.settled) settled
            FROM erp_sale_release r JOIN erp_trade_order o ON o.id=r.order_id
            JOIN erp_trade_line l ON l.order_id=o.id AND l.revision=o.revision GROUP BY r.contract_id
            """;

    @SaCheckPermission("erp:contract:list")
    @GetMapping("/trade/contracts")
    public ServerResponseEntity<?> contracts(@RequestParam(defaultValue="") String keyword,
            @RequestParam(defaultValue="1") int current) {
        var term="%"+text(keyword,100)+"%";
        var sql="""
                FROM erp_sale_contract c JOIN erp_crm_lead d ON d.id=c.lead_id
                JOIN erp_customer a ON a.customer_id=d.customer_id
                JOIN erp_quotation q ON q.lead_id=c.lead_id AND q.revision=c.revision
                JOIN erp_product p ON p.product_id=q.product_id
                LEFT JOIN (
                """+ALLOCATION+"""
                ) t ON t.contract_id=c.id
                WHERE c.contract_no LIKE ? OR a.customer_name LIKE ? OR p.product_name LIKE ?
                """;
        var total=db.queryForObject("SELECT COUNT(*) "+sql,Long.class,term,term,term);
        var records=db.queryForList("""
                SELECT c.id,c.contract_no contractNo,c.lead_id leadId,c.revision,d.customer_id customerId,
                       a.customer_name customerName,c.created_by ownerId,CAST(c.delivery_on AS CHAR) deliveryOn,
                       p.product_name productName,q.quantity,q.price,q.quantity*q.price total,
                       q.quantity-COALESCE(t.allocated,0) remaining,COALESCE(t.delivered,0) delivered,
                       COALESCE(t.returned,0) returned,COALESCE(t.posted,0) posted,COALESCE(t.settled,0) settled,
                       GREATEST(COALESCE((SELECT SUM(amount) FROM erp_collection_plan b
                                WHERE b.contract_id=c.id AND b.due_on<CURRENT_DATE),0)-COALESCE(t.settled,0),0) overdue
                """+sql+" ORDER BY c.created_at DESC,c.id LIMIT 20 OFFSET "+Math.max(0L,((long)current-1)*20),term,term,term);
        return success(Map.of("records",records,"total",total,"me",actor()));
    }

    @SaCheckPermission("erp:contract:list")
    @GetMapping("/trade/contracts/{id}")
    public ServerResponseEntity<?> detail(@PathVariable UUID id) {
        String key=id.toString();
        long customer=single(db.queryForList("""
                SELECT l.customer_id FROM erp_sale_contract c JOIN erp_crm_lead l ON l.id=c.lead_id WHERE c.id=?
                """,Long.class,key));
        var sales=db.queryForList("""
                SELECT o.id,o.order_no orderNo,r.quantity,o.total,o.posted,o.settled,o.state
                FROM erp_sale_release r JOIN erp_trade_order o ON o.id=r.order_id
                WHERE r.contract_id=? ORDER BY o.created_at,o.id
                """,key);
        var received=sales.stream().map(s->(BigDecimal)s.get("settled")).reduce(BigDecimal.ZERO,BigDecimal::add);
        var plan=db.queryForList("""
                SELECT CAST(due_on AS CHAR) dueOn,amount,(due_on<CURRENT_DATE) overdue
                FROM erp_collection_plan WHERE contract_id=? ORDER BY due_on
                """,key);
        for (var part:plan) {
            BigDecimal applied=received.min((BigDecimal)part.get("amount"));
            part.put("received",applied);
            received=received.subtract(applied);
        }
        return success(Map.of("orders",sales,"plan",plan,"credit",TradePolicy.credit(db,customer)));
    }

    @SaCheckPermission({"erp:contract:list","erp:contract:edit","erp:trade:edit","erp:sales:list"})
    @PostMapping("/trade/contracts/{id}/orders")
    public ServerResponseEntity<?> release(@PathVariable UUID id,@RequestBody Release input) {
        return success(createOrder(id.toString(),input));
    }

    private TradeOrders.Order createOrder(String key,Release input) {
        var signed=single(db.query("""
                SELECT l.customer_id,c.created_by,c.contract_no,q.product_id,q.warehouse_id,q.quantity,q.price,c.delivery_on,
                       (SELECT MAX(due_on) FROM erp_collection_plan WHERE contract_id=c.id) due_on
                FROM erp_sale_contract c JOIN erp_crm_lead l ON l.id=c.lead_id
                JOIN erp_quotation q ON q.lead_id=c.lead_id AND q.revision=c.revision WHERE c.id=? FOR UPDATE
                """,(r,n)->new Signed(r.getLong("customer_id"),r.getLong("created_by"),r.getString("contract_no"),
                r.getLong("product_id"),r.getLong("warehouse_id"),r.getInt("quantity"),r.getBigDecimal("price"),
                r.getObject("delivery_on",LocalDate.class),r.getObject("due_on",LocalDate.class)),key));
        check(signed.owner==actor() || StpUtil.hasPermission("*:*:*"),"仅签约人可以分批转单");
        check(input.id!=null && input.quantity>0,"请填写本次转单数量");
        TradePolicy.checkCredit(db,signed.customer,signed.price.multiply(BigDecimal.valueOf(input.quantity)));
        long used=db.queryForObject("SELECT COALESCE(MAX(allocated),0) FROM ("+ALLOCATION+") t WHERE t.contract_id=?",Long.class,key);
        check(used+input.quantity<=signed.quantity,"转单数量超过合同余量");
        check(db.queryForObject("SELECT COUNT(*) FROM erp_trade_order WHERE id=?",Integer.class,input.id.toString())==0,
                "此转单编号已经使用");
        var item=new TradeOrders.Item(signed.product,signed.warehouse,input.quantity,signed.price);
        var order=orders.save(TradeOrders.Kind.SALE,new TradeOrders.Draft(input.id,0,signed.customer,signed.delivery,
                signed.due.isBefore(signed.delivery)?signed.delivery:signed.due,"销售合同 "+signed.no,List.of(item),null),actor());
        db.update("INSERT INTO erp_sale_release(order_id,contract_id,quantity) VALUES(?,?,?)",order.id(),key,input.quantity);
        return order;
    }

    @SaCheckPermission("erp:contract:list")
    @GetMapping("/trade/credit/{customer}")
    public ServerResponseEntity<?> credit(@PathVariable long customer) {
        return success(TradePolicy.credit(db,customer));
    }

    @SaCheckPermission({"erp:contract:list","erp:contract:credit"})
    @PostMapping("/trade/credit/{customer}")
    public ServerResponseEntity<?> limit(@PathVariable long customer,@RequestBody Credit input) {
        money(input.amount);
        lockCustomer(db,customer);
        db.update("""
                INSERT INTO erp_customer_credit(customer_id,amount,updated_by) VALUES(?,?,?)
                ON DUPLICATE KEY UPDATE amount=VALUES(amount),updated_by=VALUES(updated_by)
                """,customer,input.amount,actor());
        return success(TradePolicy.credit(db,customer));
    }
}
