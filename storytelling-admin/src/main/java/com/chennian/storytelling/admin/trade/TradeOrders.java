package com.chennian.storytelling.admin.trade;

import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.admin.commercial.TradePolicy;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@Transactional
public class TradeOrders {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public enum Kind { PURCHASE, SALE }
    public record Request(UUID id,long productId,long warehouseId,int quantity,String reason) {}
    public record Item(long productId,long warehouseId,int quantity,BigDecimal price) {}
    public record Draft(UUID id,int revision,Long partnerId,LocalDate deliveryOn,LocalDate dueOn,
                        String reason,List<Item> lines,UUID requestId) {}
    public record Order(String id,String orderNo,Kind kind,String state,int revision,long ownerId,
                        long partnerId,String partnerName,LocalDate deliveryOn,LocalDate dueOn,String reason,
                        BigDecimal total,BigDecimal posted,BigDecimal settled,String createdAt,String closeNote) {}
    public record Line(long id,long productId,long warehouseId,String productCode,String productName,
                       String warehouseName,String unit,BigDecimal price,int quantity,int fulfilled,int returned) {}
    public record Decision(boolean approved,String comment) {}
    public record Version(int revision,String note) {}
    public record Sync(String orderId,int revision,String instanceId,String applicant,String state,
                       String reviewer,String comment) {}

    static void check(boolean ok,String message) {
        if (!ok) throw new ServiceException(message);
    }

    static String text(String value,int limit) {
        String s = Objects.toString(value,"").strip();
        check(s.length()<=limit,"备注过长");
        return s;
    }

    String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException ex) { throw new ServiceException("单据格式错误"); }
    }
    JsonNode decode(String value) {
        try { return json.readTree(value); }
        catch (JsonProcessingException ex) { throw new ServiceException("快照读取失败"); }
    }

    public Order order(String id,Kind kind,boolean lock) {
        var rows = db.query("SELECT * FROM erp_trade_order WHERE id=?" + (lock ? " FOR UPDATE" : ""),
                (r,n) -> new Order(id,r.getString("order_no"),Kind.valueOf(r.getString("kind")),
                        r.getString("state"),r.getInt("revision"),r.getLong("owner_id"),
                        r.getLong("partner_id"),r.getString("partner_name"),r.getObject("delivery_on", LocalDate.class),
                        r.getObject("due_on", LocalDate.class),r.getString("reason"),r.getBigDecimal("total"),
                        r.getBigDecimal("posted"),r.getBigDecimal("settled"),r.getString("created_at"),r.getString("close_note")),id);
        check(!rows.isEmpty() && (kind==null || rows.getFirst().kind==kind),"找不到此单据");
        return rows.getFirst();
    }

    public List<Line> lines(Order order) {
        return db.query("SELECT * FROM erp_trade_line WHERE order_id=? AND revision=? ORDER BY id",
                (r,n) -> new Line(r.getLong("id"),r.getLong("product_id"),r.getLong("warehouse_id"),
                        r.getString("product_code"),r.getString("product_name"),r.getString("warehouse_name"),
                        r.getString("unit"),r.getBigDecimal("price"),r.getInt("quantity"),
                        r.getInt("fulfilled"),r.getInt("returned")),order.id,order.revision);
    }

    public String request(Request input,long actor) {
        check(input.id!=null && input.quantity>0 && !text(input.reason,200).isEmpty(),"请填写正数数量与采购原因");
        String id=input.id.toString();
        int n=db.update("""
                INSERT INTO erp_purchase_request(id,product_id,warehouse_id,quantity,reason,owner_id)
                SELECT ?,p.product_id,w.id,?,?,? FROM erp_product p JOIN erp_warehouse w ON w.id=?
                WHERE p.product_id=? AND p.status=1 AND w.status=1
                ON DUPLICATE KEY UPDATE id=erp_purchase_request.id
                """,id,input.quantity,input.reason.strip(),actor,input.warehouseId,input.productId);
        check(n>0 || db.queryForObject("SELECT COUNT(*) FROM erp_purchase_request WHERE id=?",Integer.class,id)>0,
                "商品或仓库不可用");
        check(db.queryForObject("""
                SELECT COUNT(*) FROM erp_purchase_request WHERE id=? AND product_id=? AND warehouse_id=?
                AND quantity=? AND reason=? AND owner_id=?
                """,Integer.class,id,input.productId,input.warehouseId,input.quantity,input.reason.strip(),actor)==1,"需求编号重复");
        return id;
    }

    public Order save(Kind kind,Draft draft,long actor) {
        check(draft.id!=null && draft.partnerId!=null && draft.deliveryOn!=null && draft.dueOn!=null
                && !draft.dueOn.isBefore(draft.deliveryOn),"请填写往来单位、交付及到期日期，到期日不能早于交付日");
        check(draft.lines!=null && !draft.lines.isEmpty() && draft.lines.size()<=50,"每单需有 1 至 50 行明细");
        String id=draft.id.toString();
        String partnerSql=kind==Kind.PURCHASE ?
                "SELECT supplier_name FROM erp_supplier WHERE supplier_id=? AND status<>'inactive'" :
                "SELECT customer_name FROM erp_customer WHERE customer_id=? AND status=1";
        var partners=db.queryForList(partnerSql,String.class,draft.partnerId);
        check(!partners.isEmpty(),"往来单位不存在或已停用");
        Set<String> unique=new HashSet<>();
        BigDecimal total=BigDecimal.ZERO;
        for (var line:draft.lines) {
            check(line!=null && line.quantity>0 && line.price!=null && line.price.signum()>=0 &&
                    line.price.scale()<=2 && line.price.compareTo(new BigDecimal("1E14"))<0,"核对数量与单价，单价最多两位小数");
            check(unique.add(line.productId+":"+line.warehouseId),"同一商品和仓库只能出现一行");
            total=total.add(line.price.multiply(BigDecimal.valueOf(line.quantity)));
        }
        check(total.compareTo(new BigDecimal("1E18"))<0,"总额超出范围");
        var reason=text(draft.reason,500);
        if (draft.revision==0) {
            var no=(kind==Kind.PURCHASE?"CG":"XS")+id.replace("-","").substring(0,16).toUpperCase(Locale.ROOT);
            db.update("""
                    INSERT INTO erp_trade_order(id,order_no,kind,state,revision,owner_id,partner_id,partner_name,
                    delivery_on,due_on,reason,total) VALUES(?,?,?,'DRAFT',1,?,?,?,?,?,?,?)
                    ON DUPLICATE KEY UPDATE id=id
                    """,id,no,kind.name(),actor,draft.partnerId,partners.getFirst(),draft.deliveryOn,draft.dueOn,reason,total);
            var existing=order(id,kind,true);
            check(existing.ownerId==actor,"单号冲突");
            if (!lines(existing).isEmpty()) {
                var saved=lines(existing);
                check(existing.revision==1 && existing.partnerId==draft.partnerId && existing.deliveryOn.equals(draft.deliveryOn)
                        && existing.dueOn.equals(draft.dueOn) && existing.reason.equals(reason) && saved.size()==draft.lines.size(),
                        "单据已保存，请刷新后查看");
                for (int i=0;i<saved.size();i++) {
                    var a=saved.get(i); var b=draft.lines.get(i);
                    check(a.productId==b.productId && a.warehouseId==b.warehouseId && a.quantity==b.quantity
                            && a.price.compareTo(b.price)==0,"单据明细已保存，请刷新后查看");
                }
                return existing;
            }
        } else {
            var current=order(id,kind,true);
            check(current.ownerId==actor && current.revision==draft.revision && Set.of("DRAFT","REJECTED").contains(current.state),
                    "只能修改本人最新的草稿或驳回单");
            TradePolicy.checkRevision(db,current,draft);
            db.update("""
                    UPDATE erp_trade_order SET state='DRAFT',revision=revision+1,partner_id=?,partner_name=?,
                    delivery_on=?,due_on=?,reason=?,total=? WHERE id=?
                    """,draft.partnerId,partners.getFirst(),draft.deliveryOn,draft.dueOn,reason,total,id);
        }
        for (var line:draft.lines) {
            int n=db.update("""
                    INSERT INTO erp_trade_line(order_id,revision,product_id,warehouse_id,product_code,product_name,
                    warehouse_name,unit,price,quantity)
                    SELECT ?,?,p.product_id,w.id,p.product_code,p.product_name,w.warehouse_name,p.unit,?,?
                    FROM erp_product p JOIN erp_warehouse w ON w.id=? WHERE p.product_id=? AND p.status=1 AND w.status=1
                    """,id,draft.revision+1,line.price,line.quantity,line.warehouseId,line.productId);
            check(n==1,"商品或仓库不存在或已停用");
        }
        if (draft.requestId!=null) {
            check(kind==Kind.PURCHASE && draft.revision==0 && db.update("""
                    UPDATE erp_purchase_request r SET order_id=? WHERE r.id=? AND r.order_id IS NULL AND r.rfq_id IS NULL
                    AND EXISTS (SELECT 1 FROM erp_trade_line l WHERE l.order_id=? AND l.product_id=r.product_id
                    AND l.warehouse_id=r.warehouse_id AND l.quantity>=r.quantity)
                    """,id,draft.requestId.toString(),id)==1,"该需求已转单，或采购数量未覆盖申请");
        }
        check(db.queryForObject("""
                SELECT COUNT(*) FROM erp_purchase_request r WHERE r.order_id=? AND NOT EXISTS
                (SELECT 1 FROM erp_trade_line l WHERE l.order_id=r.order_id AND l.revision=?
                AND l.product_id=r.product_id AND l.warehouse_id=r.warehouse_id AND l.quantity>=r.quantity)
                """,Integer.class,id,draft.revision+1)==0,"关联的采购需求未满足");
        return order(id,kind,false);
    }

    public Order freeze(Kind kind,String id,int revision,long actor) {
        var o=order(id,kind,true);
        check(o.ownerId==actor && o.revision==revision,"仅制单人可提交当前版本");
        if ("SUBMITTED".equals(o.state) || "PENDING".equals(o.state)) return o;
        check("DRAFT".equals(o.state),"只能提交草稿");
        if (kind==Kind.SALE) TradePolicy.checkCredit(db,o.partnerId,o.total);
        var snapshot=json.valueToTree(o);
        ((com.fasterxml.jackson.databind.node.ObjectNode)snapshot).set("lines",json.valueToTree(lines(o)));
        db.update("INSERT INTO erp_trade_review(order_id,revision,state,snapshot) VALUES(?,?,'SUBMITTED',?)",
                id,revision,encode(snapshot));
        db.update("UPDATE erp_trade_order SET state='SUBMITTED' WHERE id=?",id);
        return order(id,kind,false);
    }

    public JsonNode frozen(String id,int revision,long actor) {
        var order=order(id,null,false);
        check(order.ownerId==actor && order.revision==revision && Set.of("SUBMITTED","PENDING").contains(order.state),
                "未找到本人待审版本");
        return decode(db.queryForObject("SELECT snapshot FROM erp_trade_review WHERE order_id=? AND revision=?",String.class,id,revision));
    }

    public Order sync(Kind kind,String id,int revision,Sync result) {
        var o=order(id,kind,true);
        check(o.revision==revision && id.equals(result.orderId) && result.revision==revision
                && Long.toString(o.ownerId).equals(result.applicant) && result.instanceId!=null
                && Set.of("APPROVED","REJECTED","PENDING").contains(result.state),"审批结果与单据不一致");
        if (!Set.of("SUBMITTED","PENDING").contains(o.state)) return o;
        boolean decided=!"PENDING".equals(result.state);
        check(!decided || result.reviewer!=null && !result.reviewer.equals(result.applicant),"审批人不符");
        check(db.update("""
                UPDATE erp_trade_review SET state=?,reviewer_id=?,comment=?,instance_id=?,
                decided_at=IF(?,CURRENT_TIMESTAMP(3),NULL) WHERE order_id=? AND revision=?
                AND (instance_id IS NULL OR instance_id=?)
                """,result.state,result.reviewer,result.comment,result.instanceId,decided,id,revision,result.instanceId)==1,
                "审批实例不匹配");
        db.update("UPDATE erp_trade_order SET state=? WHERE id=?",result.state,id);
        return order(id,kind,false);
    }

    public Order close(Kind kind,String id,Version version,long actor) {
        var order=order(id,kind,true);
        String note=text(version.note,200);
        check(order.ownerId==actor && order.revision==version.revision && !note.isEmpty(),"仅制单人可关闭，请填写原因");
        if ("CLOSED".equals(order.state)) return order;
        check(Set.of("DRAFT","REJECTED","APPROVED","PARTIAL").contains(order.state),"正在审批或已完成的订单不可关闭");
        if (kind==Kind.PURCHASE) com.chennian.storytelling.admin.operations.InspectionHold.checkClose(db,id);
        db.update("UPDATE erp_trade_order SET state='CLOSED',close_note=?,closed_by=? WHERE id=?",note,actor,id);
        db.update("UPDATE erp_purchase_request SET order_id=NULL WHERE order_id=? AND ?=0",id,lines(order).stream().mapToLong(Line::fulfilled).sum());
        return order(id,kind,false);
    }
}
