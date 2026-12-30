package com.chennian.storytelling.admin.trade;

import com.chennian.storytelling.bean.dto.InventoryMovement;
import com.chennian.storytelling.service.InventoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.chennian.storytelling.admin.trade.TradeOrders.*;

@Service
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@Transactional
public class Reservations {
    private final TradeOrders orders;
    private final JdbcTemplate db;
    private final InventoryService inventory;
    public record Hold(UUID id,UUID orderId,long lineId,int quantity) {}
    private record Allocation(String id,int remaining) {}
    private List<Allocation> holds(long lineId){
        return db.query("SELECT id,remaining FROM erp_stock_reservation WHERE line_id=? AND remaining>0 ORDER BY created_at,id FOR UPDATE",
                (r,n)->new Allocation(r.getString(1),r.getInt(2)),lineId);
    }
    public String reserve(Hold h,long actor,String name){
        check(h.id!=null && h.orderId!=null && h.quantity>0,"请选择单据并填写正数数量");
        var order=orders.order(h.orderId.toString(),Kind.SALE,true);
        String id=h.id.toString();
        var prior=db.queryForList("SELECT id FROM erp_stock_reservation WHERE id=? AND order_id=? AND line_id=? AND quantity=? AND actor_id=?",id,order.id(),h.lineId,h.quantity,actor);
        if(!prior.isEmpty())return id;
        check(Set.of("APPROVED","PARTIAL").contains(order.state()),"当前单据不能预留");
        Line line=line(order,h.lineId);
        int held=holds(h.lineId).stream().mapToInt(Allocation::remaining).sum();
        check(h.quantity<=line.quantity()-line.fulfilled()-held,"超过未分配量");
        db.update("INSERT INTO erp_stock_reservation(id,order_id,line_id,quantity,remaining,actor_id) VALUES(?,?,?,?,?,?)",id,order.id(),h.lineId,h.quantity,h.quantity,actor);
        post(line,id,h.quantity,true,actor,name);
        return id;
    }
    private Line line(Order order,long id){
        return orders.lines(order).stream().filter(l->l.id()==id).findFirst().orElseThrow(()->new com.chennian.storytelling.common.exception.ServiceException("订单行不存在"));
    }
    private void post(Line line,String id,int amount,boolean lock,long actor,String name){
        inventory.post(lock?InventoryMovement.Action.RESERVE:InventoryMovement.Action.RELEASE,
                List.of(new InventoryMovement((lock?"H:":"R:")+id,line.productId(),line.warehouseId(),null,amount,lock?"销售预留":"释放预留",null)),actor,name);
    }
    public void release(String id,long actor,String name){
        var ids=db.queryForList("SELECT order_id FROM erp_stock_reservation WHERE id=?",String.class,id);
        check(!ids.isEmpty(),"预留不存在");
        var order=orders.order(ids.getFirst(),Kind.SALE,true);
        for(Line l:orders.lines(order))for(Allocation h:holds(l.id()))if(h.id.equals(id))consume(l,h,h.remaining,actor,name,false);
    }
    private void consume(Line l,Allocation h,int amount,long actor,String name,boolean shipping){
        int left=h.remaining-amount;
        db.update("UPDATE erp_stock_reservation SET remaining=? WHERE id=?",left,h.id);
        if(!shipping)db.update("UPDATE erp_pick_list SET state='CANCELLED' WHERE reservation_id=? AND state IN ('OPEN','CHECKED')",h.id);
        post(l,h.id+":"+left,amount,false,actor,name);
    }
    // Called only within the order lock and the same transaction as the physical issue.
    public void dispatch(Line line,int amount,String pick,long actor,String name){
        for(Allocation h:holds(line.id())){
            if (pick!=null && !pick.equals(h.id))continue;
            int part=Math.min(h.remaining,amount);
            consume(line,h,part,actor,name,pick!=null);
            if((amount-=part)==0)return;
        }
        check(pick==null,"拣货预留已变化");
    }
    public Order close(String id,Version version,long actor,String name){
        var order=orders.order(id,Kind.SALE,true);
        Order result=orders.close(Kind.SALE,id,version,actor);
        for(Line line:orders.lines(order).stream().sorted(Comparator.comparingLong(Line::productId)).toList())
            for(Allocation h:holds(line.id()))consume(line,h,h.remaining,actor,name,false);
        return result;
    }
}
