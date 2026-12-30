package com.chennian.storytelling.admin.trade;

import com.chennian.storytelling.bean.dto.InventoryMovement;
import com.chennian.storytelling.service.InventoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import static com.chennian.storytelling.admin.trade.TradeOrders.*;

@Service
@Profile({"acceptance", "business"})
@Transactional(rollbackFor=Exception.class)
@RequiredArgsConstructor
public class TradeLedger {
    private final JdbcTemplate db;
    private final TradeOrders orders;
    private final Reservations reservations;
    private final InventoryService inventory;
    public record Movement(long lineId,int quantity,String originalNo) {}
    public record Batch(UUID id,int revision,List<Movement> lines,String note) {}
    public record Payment(UUID id,BigDecimal amount,boolean refund,String note) {}

    // Both new postings and retries enter with the order locked. The entry's
    // primary key disallows reuse across orders, including simultaneous calls.
    private boolean repeated(UUID id,String order,long actor,String type,Object payload) {
        check(id!=null,"请提供本次业务编号");
        var rows=db.queryForList("SELECT order_id,actor_id,event_type,payload FROM erp_trade_entry WHERE id=? FOR UPDATE",id.toString());
        if (rows.isEmpty()) return false;
        var row=rows.getFirst();
        check(order.equals(row.get("order_id")) && ((Number)row.get("actor_id")).longValue()==actor
                && type.equals(row.get("event_type")) && orders.decode(row.get("payload").toString()).equals(orders.decode(orders.encode(payload))),
                "业务编号已用于不同操作");
        return true;
    }

    private void record(Order order,UUID id,long actor,String name,String type,Object payload,BigDecimal amount,String note) {
        db.update("""
                INSERT INTO erp_trade_entry(id,order_id,event_type,amount,actor_id,actor_name,note,payload)
                VALUES(?,?,?,?,?,?,?,?)
                """,id.toString(),order.id(),type,amount,actor,name,text(note,200),orders.encode(payload));
    }

    public Order move(Kind kind,String id,Batch batch,boolean returning,long actor,String name) {
        return move(kind,id,batch,returning,actor,name,null);
    }

    public Order move(Kind kind,String id,Batch batch,boolean returning,long actor,String name,String reservation) {
        var order=orders.order(id,kind,true);
        String event=returning?"RETURN":"FULFILL";
        if (repeated(batch.id,id,actor,event,batch)) return order;
        check(order.revision()==batch.revision && (returning ?
                Set.of("PARTIAL","COMPLETED","CLOSED") : Set.of("APPROVED","PARTIAL")).contains(order.state()),
                "当前版本或审批状态不允许操作");
        check(db.queryForObject("""
                SELECT COUNT(*) FROM erp_trade_review WHERE order_id=? AND revision=? AND state='APPROVED'
                AND reviewer_id<>? AND instance_id IS NOT NULL
                """,Integer.class,id,batch.revision,order.ownerId())==1,"请先完成独立审核");
        check(batch.lines!=null && !batch.lines.isEmpty() && batch.lines.size()<=50,"请填写 1 至 50 行收发数量");
        String note=text(batch.note,200);
        check(!returning || !note.isEmpty(),"请填写退货原因");
        Map<Long,Line> lines=orders.lines(order).stream().collect(Collectors.toMap(Line::id, Function.identity()));
        BigDecimal amount=BigDecimal.ZERO;
        Set<Long> seen=new HashSet<>();
        for (var move:batch.lines) {
            check(move!=null && move.quantity>0 && lines.containsKey(move.lineId) && seen.add(move.lineId),
                    "明细无效、数量未填写或同一行重复");
            var line=lines.get(move.lineId);
            if (returning) {
                check(move.originalNo!=null && move.quantity<=line.fulfilled()-line.returned(),"退货超过已履约数量");
                var original=db.queryForList("""
                        SELECT m.quantity-COALESCE((SELECT SUM(r.quantity) FROM erp_trade_movement r WHERE r.original_no=m.business_no),0)
                        FROM erp_trade_movement m WHERE m.business_no=? AND m.line_id=? AND m.original_no IS NULL
                        """,Integer.class,move.originalNo,line.id());
                check(!original.isEmpty() && original.getFirst()>=move.quantity,"原收发单不匹配或可退数量不足");
            } else {
                check(move.originalNo==null && move.quantity<=line.quantity()-line.fulfilled(),"本次收发超过未履约数量");
            }
            if(!returning && kind==Kind.PURCHASE)
                com.chennian.storytelling.admin.operations.InspectionHold.check(db,line.id(),line.quantity()-line.fulfilled(),move.quantity());
            amount=amount.add(line.price().multiply(BigDecimal.valueOf(move.quantity)));
        }
        record(order,batch.id,actor,name,event,batch,amount,note);
        boolean inbound=(kind==Kind.PURCHASE)!=returning;
        var action=inbound? InventoryMovement.Action.IN : InventoryMovement.Action.OUT;
        // InventoryService.post accepts one IN/OUT line per call. Use the same
        // transaction and product lock order as stocktake, and one stable key per line.
        var sorted=batch.lines.stream().sorted(Comparator.comparingLong(m -> lines.get(m.lineId).productId())).toList();
        for (var move:sorted) {
            var line=lines.get(move.lineId);
            String number="TR:"+batch.id+":"+move.lineId;
            String reason=order.orderNo()+(returning?" 退货":" 履约");
            var change=new InventoryMovement(number,line.productId(),line.warehouseId(),null,move.quantity,reason,null);
            if(!returning && kind==Kind.SALE) reservations.dispatch(line,move.quantity,reservation,actor,name);
            inventory.post(action,List.of(change),actor,name);
            db.update("""
                    INSERT INTO erp_trade_movement(business_no,entry_id,line_id,quantity,original_no)
                    VALUES(?,?,?,?,?)
                    """,number,batch.id.toString(),line.id(),move.quantity,move.originalNo);
            db.update("INSERT IGNORE INTO erp_document_link(source_no,target_no,relation) VALUES(?,?,?)",order.orderNo(),number,returning?"退货":"履约");
            db.update(returning ? "UPDATE erp_trade_line SET returned=returned+? WHERE id=?"
                    : "UPDATE erp_trade_line SET fulfilled=fulfilled+? WHERE id=?",move.quantity,line.id());
        }
        if (returning) {
            db.update("UPDATE erp_trade_order SET posted=posted-? WHERE id=?",amount,id);
        } else {
            boolean complete=orders.lines(order).stream().allMatch(l -> l.fulfilled()==l.quantity());
            db.update("""
                    UPDATE erp_trade_order SET posted=posted+?,state=?,completed_at=IF(?,CURRENT_TIMESTAMP(3),NULL) WHERE id=?
                    """,amount,complete?"COMPLETED":"PARTIAL",complete,id);
        }
        return orders.order(id,kind,false);
    }

    static BigDecimal settle(BigDecimal posted,BigDecimal settled,BigDecimal amount,boolean refund) {
        check(amount!=null && amount.signum()>0 && amount.scale()<=2,"金额须为正数且最多两位小数");
        BigDecimal due=posted.subtract(settled);
        check((refund ? due.negate() : due).compareTo(amount)>=0,"核销金额或方向与当前未结余额不符");
        return refund?settled.subtract(amount):settled.add(amount);
    }

    public Order pay(String id,Payment payment,long actor,String name) {
        var order=orders.order(id,null,true);
        String event=payment.refund?"REFUND":"SETTLE";
        if (repeated(payment.id,id,actor,event,payment)) return order;
        var settled=settle(order.posted(),order.settled(),payment.amount,payment.refund);
        check(!text(payment.note,200).isEmpty(),"请填写收付款凭据或备注");
        record(order,payment.id,actor,name,event,payment,payment.amount,payment.note);
        db.update("UPDATE erp_trade_order SET settled=? WHERE id=?",settled,id);
        return orders.order(id,null,false);
    }
}
