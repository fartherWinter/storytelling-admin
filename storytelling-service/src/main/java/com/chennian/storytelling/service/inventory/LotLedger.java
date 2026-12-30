package com.chennian.storytelling.service.inventory;

import com.chennian.storytelling.bean.dto.InventoryMovement;
import com.chennian.storytelling.common.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Shares the product lock and transaction of InventoryService.post, including legacy and MRP movements. */
@Component
@Profile({"acceptance","business"})
@RequiredArgsConstructor
public class LotLedger {
    private final JdbcTemplate db;
    private record Part(long id,long lot,String serial,int amount) {}
    private record Instruction(Long lot, long location, String serial, String rule) {}

    public void record(InventoryMovement line, long warehouse, int change, InventoryMovement.Action action) {
        String no=line.businessNo();
        long product=line.productId();
        if (change>0 && action==InventoryMovement.Action.TRANSFER) {
            var moved=db.query("""
                SELECT d.id,d.lot_id,d.serial_no,-t.delta FROM erp_stock_trace t
                JOIN erp_stock_detail d ON d.id=t.detail_id WHERE t.business_no=? AND t.delta<0
                """, (r,n)->new Part(r.getLong(1),r.getLong(2),r.getString(3),r.getInt(4)),no);
            if(moved.stream().mapToInt(Part::amount).sum()!=change) throw new ServiceException("调拨批次不平衡");
            for(var p:moved) add(no,p.lot,warehouse,0,p.serial,p.amount);
            return;
        }
        var instruction=db.query("""
            SELECT lot_id,location_id,serial_no,strategy FROM erp_stock_instruction
            WHERE business_no=? AND product_id=? AND warehouse_id=?
            """,(r,n)->new Instruction(r.getObject(1,Long.class),r.getLong(2),r.getString(3),r.getString(4)),no,product,warehouse)
            .stream().findFirst().orElse(new Instruction(null,0,"","FEFO"));
        if(change>0){
            Long lot=instruction.lot;
            if(lot==null){
                db.update("INSERT IGNORE INTO erp_stock_lot(product_id,batch_no) VALUES(?,'DEFAULT')",product);
                lot=db.queryForObject("SELECT id FROM erp_stock_lot WHERE product_id=? AND batch_no='DEFAULT'",Long.class,product);
            }
            add(no,lot,warehouse,instruction.location,instruction.serial,change);
            return;
        }
        int left=-change;
        var parts=db.query("""
            SELECT d.id,d.lot_id,d.serial_no,d.quantity FROM erp_stock_detail d JOIN erp_stock_lot l ON l.id=d.lot_id
            WHERE l.product_id=? AND d.warehouse_id=? AND d.quantity>0 AND (? IS NULL OR d.lot_id=?)
              AND (?=0 OR d.location_id=?) AND (?='' OR d.serial_no=?)
            ORDER BY IF(?='FEFO',COALESCE(l.expiry_date,'9999-12-31'),NULL),l.created_at,d.id FOR UPDATE
            """,(r,n)->new Part(r.getLong(1),r.getLong(2),r.getString(3),r.getInt(4)),product,warehouse,
            instruction.lot,instruction.lot,instruction.location,instruction.location,instruction.serial,instruction.serial,instruction.rule);
        for(var p:parts){
            int amount=Math.min(left,p.amount);
            db.update("UPDATE erp_stock_detail SET quantity=quantity-? WHERE id=?",amount,p.id);
            trace(no,p.id,-amount);
            if((left-=amount)==0)return;
        }
        throw new ServiceException("所选批次或库位库存不足，请核对明细");
    }

    public void add(String no,long lot,long warehouse,long location,String serial,int amount){
        if(!serial.isEmpty() && (amount!=1 || db.queryForObject(
            "SELECT COUNT(*) FROM erp_stock_detail WHERE active_serial=?",Integer.class,serial)>0))
            throw new ServiceException("序列号已在库或数量不为一");
        db.update("""
            INSERT INTO erp_stock_detail(lot_id,warehouse_id,location_id,serial_no,quantity) VALUES(?,?,?,?,?)
            ON DUPLICATE KEY UPDATE quantity=quantity+VALUES(quantity)
            """,lot,warehouse,location,serial,amount);
        long id=db.queryForObject("SELECT id FROM erp_stock_detail WHERE lot_id=? AND warehouse_id=? AND location_id=? AND serial_no=?",Long.class,lot,warehouse,location,serial);
        trace(no,id,amount);
    }
    public void trace(String no,long id,int amount){
        db.update("INSERT INTO erp_stock_trace(business_no,detail_id,delta) VALUES(?,?,?)",no,id,amount);
    }
}
