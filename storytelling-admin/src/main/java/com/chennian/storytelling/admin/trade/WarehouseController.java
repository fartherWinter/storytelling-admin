package com.chennian.storytelling.admin.trade;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.bean.dto.InventoryMovement;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.service.InventoryService;
import com.chennian.storytelling.service.inventory.LotLedger;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.*;
import static com.chennian.storytelling.admin.trade.TradeOrders.*;
import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@Profile({"business","acceptance"})
@RequestMapping("/erp/wms")
@RequiredArgsConstructor
@Transactional
public class WarehouseController {
    private final JdbcTemplate db;
    private final InventoryService inventory;
    private final TradeLedger ledger;
    private final Reservations reservations;
    private final LotLedger lots;
    private final ObjectMapper json;
    private static long actor(){ return SecurityUtils.getUserId(); }
    private static String user(){ return SecurityUtils.getUserName(); }
    private static String required(String s,int n){String t=text(s,n); check(!t.isBlank(),"请填写必填项");return t;}
    public record Place(long parentId,String code,String name){}
    public record StockMove(UUID id,long productId,long warehouseId,long locationId,String batchNo,LocalDate expiryDate,
                            String serialNo,int quantity,String strategy,long detailId){}
    public record Pick(UUID id,UUID reservationId,String wave){}
    public record Shipping(UUID id, UUID pickId,String carrier,String trackingNo){}
    public record Label(String value){}

    @SaCheckPermission("erp:wms:list")
    @GetMapping({"/warehouses","/zones","/locations"})
    public ServerResponseEntity<?> places(){
        return success(Map.of("warehouses",db.queryForList("SELECT id,warehouse_code code,warehouse_name name FROM erp_warehouse WHERE status=1 ORDER BY id"),
            "zones",db.queryForList("SELECT id,name,warehouse_id warehouseId FROM erp_warehouse_zone ORDER BY id"),
            "locations",db.queryForList("SELECT l.id,l.code,z.name zone,z.warehouse_id warehouseId FROM erp_warehouse_location l JOIN erp_warehouse_zone z ON l.zone_id=z.id ORDER BY l.id")));
    }
    @SaCheckPermission("erp:wms:edit")
    @PostMapping("/{kind:warehouses|zones|locations}")
    public ServerResponseEntity<?> create(@PathVariable String kind,@RequestBody Place p){
        return success(switch(kind){
            case "warehouses" -> db.update("INSERT INTO erp_warehouse(warehouse_code,warehouse_name) VALUES(?,?)",required(p.code,60),required(p.name,80));
            case "zones" -> db.update("INSERT INTO erp_warehouse_zone(warehouse_id,name) VALUES(?,?)",p.parentId,required(p.name,80));
            default -> db.update("INSERT INTO erp_warehouse_location(zone_id,code) VALUES(?,?)",p.parentId,required(p.code,64));
        });
    }
    @SaCheckPermission("erp:wms:list")
    @GetMapping("/{kind:lots|serials|barcodes|expiry-alerts}")
    public ServerResponseEntity<?> stock(@PathVariable String kind,@RequestParam(defaultValue="") String keyword,
            @RequestParam(defaultValue="1") int page){
        String q="%"+text(keyword,100)+"%";
        return success(db.queryForList("""
            SELECT d.id,l.batch_no batchNo,l.expiry_date expiryDate,p.product_code code,p.product_name product,
            p.product_id productId,w.warehouse_name warehouse,w.id warehouseId,d.quantity,d.serial_no serialNo,
            COALESCE(b.code,'默认库位') location FROM erp_stock_detail d JOIN erp_stock_lot l ON l.id=d.lot_id
            JOIN erp_product p ON p.product_id=l.product_id JOIN erp_warehouse w ON w.id=d.warehouse_id
            LEFT JOIN erp_warehouse_location b ON b.id=d.location_id WHERE d.quantity>0 AND
            (p.product_code LIKE ? OR l.batch_no LIKE ? OR p.product_name LIKE ? OR d.serial_no LIKE ?)
            AND (?<>'serials' OR d.serial_no<>'') AND (?<>'expiry-alerts' OR l.expiry_date<=CURRENT_DATE+INTERVAL 30 DAY)
            ORDER BY l.expiry_date IS NULL,l.expiry_date,d.id DESC LIMIT 51 OFFSET ?
            """,q,q,q,q,kind,kind,Math.max(0L,page-1L)*50));
    }
    @SaCheckPermission("erp:wms:list")
    @GetMapping("/trace/{code}")
    public ServerResponseEntity<?> trace(@PathVariable String code){
        return success(db.queryForList("""
          SELECT t.business_no businessNo,t.created_at atTime,p.product_name product,l.batch_no batchNo,
          d.serial_no serialNo,w.warehouse_name warehouse,COALESCE(b.code,'默认库位') location,t.delta,
          k.source_no orderNo FROM erp_stock_trace t JOIN erp_stock_detail d ON d.id=t.detail_id
          JOIN erp_stock_lot l ON l.id=d.lot_id JOIN erp_product p ON p.product_id=l.product_id
          JOIN erp_warehouse w ON w.id=d.warehouse_id LEFT JOIN erp_warehouse_location b ON b.id=d.location_id
          LEFT JOIN erp_document_link k ON k.target_no=t.business_no
          WHERE ? IN (l.batch_no,d.serial_no,t.business_no,p.product_code,k.source_no) ORDER BY t.id DESC LIMIT 300
          """,required(code,100)));
    }
    @SaCheckPermission({"erp:wms:edit","erp:inventory:adjust"})
    @PostMapping("/{kind:putaways|issues|relocations|stocktakes}")
    public ServerResponseEntity<?> stockMove(@PathVariable String kind,@RequestBody StockMove m) throws Exception {
        check(m.id!=null && m.quantity>=0 && (m.quantity>0 || "stocktakes".equals(kind)),"请核对数量与单号");
        String no="W:"+m.id, body=json.writeValueAsString(Map.of("kind",kind,"move",m));
        check(!db.queryForList("SELECT product_id FROM erp_product WHERE product_id=? AND status=1 FOR UPDATE",m.productId).isEmpty(),"商品未启用");
        var prior=db.queryForList("SELECT payload FROM erp_stock_instruction WHERE business_no=? AND actor_id=?",String.class,no,actor());
        if(!prior.isEmpty()){
            check(json.readTree(prior.getFirst()).equals(json.readTree(body)),"业务编号已用于不同请求");return success(no);
        }
        if(m.locationId!=0)check(db.queryForObject("SELECT COUNT(*) FROM erp_warehouse_location l JOIN erp_warehouse_zone z ON z.id=l.zone_id WHERE l.id=? AND z.warehouse_id=?",Integer.class,m.locationId,m.warehouseId)==1,"库位不属于当前仓库");
        String batch=text(m.batchNo,64), serial=text(m.serialNo,80);
        Long lot=null;
        if("putaways".equals(kind)){
            check(!batch.isEmpty() && !Set.of("DEFAULT","OPENING").contains(batch.toUpperCase(Locale.ROOT)),"请填写业务批号");
            db.update("INSERT IGNORE INTO erp_stock_lot(product_id,batch_no,expiry_date) VALUES(?,?,?)",m.productId,batch,m.expiryDate);
        }
        if(!batch.isEmpty()){
            var rows=db.queryForList("SELECT id FROM erp_stock_lot WHERE product_id=? AND batch_no=? AND (?<>'putaways' OR expiry_date<=>?)",Long.class,m.productId,batch,kind,m.expiryDate);
            check(!rows.isEmpty(),"批号不存在或效期不一致");lot=rows.getFirst();
        }
        db.update("INSERT INTO erp_stock_instruction VALUES(?,?,?,?,?,?,?,?,CAST(? AS JSON))",no,m.productId,m.warehouseId,lot,m.locationId,serial,"FIFO".equals(m.strategy)?"FIFO":"FEFO",actor(),body);
        if("relocations".equals(kind)){
            var detail=db.queryForList("""
                SELECT d.lot_id,d.serial_no FROM erp_stock_detail d JOIN erp_stock_lot l ON l.id=d.lot_id
                WHERE d.id=? AND l.product_id=? AND d.warehouse_id=? AND d.quantity>=? AND d.location_id<>? FOR UPDATE
                """,m.detailId,m.productId,m.warehouseId,m.quantity,m.locationId);
            check(!detail.isEmpty(),"移库数量不足或目标与来源相同");
            db.update("UPDATE erp_stock_detail SET quantity=quantity-? WHERE id=?",m.quantity,m.detailId);
            lots.trace(no,m.detailId,-m.quantity);
            var row=detail.getFirst();
            lots.add(no,((Number)row.get("lot_id")).longValue(),m.warehouseId,m.locationId,(String)row.get("serial_no"),m.quantity);
        }else{
            var action=switch(kind){
                case "issues" -> InventoryMovement.Action.OUT;
                case "stocktakes" -> InventoryMovement.Action.STOCKTAKE;
                default -> InventoryMovement.Action.IN;
            };
            if(action==InventoryMovement.Action.STOCKTAKE){
                cn.dev33.satoken.stp.StpUtil.checkPermission("erp:inventory:stocktake");
                check(lot==null && serial.isEmpty() && m.locationId==0,"盘点应填全仓实盘数");
            }
            inventory.post(action,List.of(new InventoryMovement(no,m.productId,m.warehouseId,null,m.quantity,"仓储作业 "+batch,null)),actor(),user());
        }
        return success(no);
    }
    @GetMapping({"/reservations","/pick-lists","/shipments"})
    @SaCheckPermission("erp:wms:pick")
    public ServerResponseEntity<?> picking(@RequestParam(defaultValue="") String keyword){
        String q="%"+text(keyword,80)+"%";
        return success(Map.of("orders",db.queryForList("""
          SELECT o.id orderId,o.order_no orderNo,o.partner_name partner,l.id lineId,l.product_name product,l.product_code code,
          l.warehouse_name warehouse,l.quantity-l.fulfilled due,l.quantity-l.fulfilled-COALESCE((SELECT SUM(r.remaining)
          FROM erp_stock_reservation r WHERE r.line_id=l.id),0) free,COALESCE(i.available_quantity,0) available
          FROM erp_trade_order o JOIN erp_trade_line l ON l.order_id=o.id AND l.revision=o.revision
          LEFT JOIN erp_inventory i ON i.product_id=l.product_id AND i.warehouse_id=l.warehouse_id
          WHERE o.kind='SALE' AND o.state IN ('APPROVED','PARTIAL') AND l.quantity>l.fulfilled AND
          (o.order_no LIKE ? OR l.product_code LIKE ? OR o.partner_name LIKE ?) ORDER BY o.delivery_on,l.id LIMIT 200
          """,q,q,q), "holds",db.queryForList("""
          SELECT r.id,r.remaining,COALESCE(m.quantity,r.quantity) quantity,l.product_name product,l.product_code code,l.warehouse_name warehouse,
          o.order_no orderNo,p.id pickId,p.wave,p.state,s.id shipmentId,s.tracking_no trackingNo,s.carrier,s.signed_by signedBy,
          s.signed_at signedAt FROM erp_stock_reservation r JOIN erp_trade_line l ON l.id=r.line_id
          JOIN erp_trade_order o ON o.id=r.order_id LEFT JOIN erp_pick_list p ON p.reservation_id=r.id
          LEFT JOIN erp_shipment s ON s.pick_id=p.id LEFT JOIN erp_trade_movement m ON m.entry_id=s.id AND m.line_id=r.line_id
          WHERE (r.remaining>0 OR s.id IS NOT NULL)
          AND (o.order_no LIKE ? OR l.product_code LIKE ? OR s.tracking_no LIKE ? OR p.wave LIKE ?)
          ORDER BY r.created_at DESC LIMIT 300
          """,q,q,q,q)));
    }
    @PostMapping("/reservations")
    @SaCheckPermission({"erp:wms:fulfill","erp:trade:fulfill"})
    public ServerResponseEntity<?> reserve(@RequestBody Reservations.Hold h){return success(reservations.reserve(h,actor(),user()));}
    @PostMapping("/reservations/{id}/release")
    @SaCheckPermission({"erp:wms:fulfill","erp:trade:fulfill"})
    public ServerResponseEntity<?> release(@PathVariable UUID id){reservations.release(id.toString(),actor(),user());return success(true);}
    @PostMapping("/pick-lists")
    @SaCheckPermission("erp:wms:fulfill")
    public ServerResponseEntity<?> pick(@RequestBody Pick p){
        check(p.id!=null && p.reservationId!=null,"请选择预留记录");
        check(!db.queryForList("SELECT id FROM erp_stock_reservation WHERE id=? AND remaining>0 FOR UPDATE",p.reservationId.toString()).isEmpty(),"预留已释放");
        db.update("""
          INSERT INTO erp_pick_list(id,reservation_id,wave,state,created_by) VALUES(?,?,?,'OPEN',?)
          ON DUPLICATE KEY UPDATE id=id
          """,p.id.toString(),p.reservationId.toString(),text(p.wave,64),actor());
        check(db.queryForObject("SELECT COUNT(*) FROM erp_pick_list WHERE id=? AND reservation_id=? AND wave=? AND created_by=?",Integer.class,p.id.toString(),p.reservationId.toString(),text(p.wave,64),actor())==1,"预留已生成拣货单");
        return success(p.id);
    }
    @PostMapping("/pick-lists/{id}/confirm")
    @SaCheckPermission("erp:wms:fulfill")
    public ServerResponseEntity<?> confirm(@PathVariable UUID id,@RequestBody Label label){
        check(db.update("""
            UPDATE erp_pick_list p JOIN erp_stock_reservation r ON r.id=p.reservation_id JOIN erp_trade_line l ON l.id=r.line_id
            SET p.state='CHECKED',p.confirmed_by=? WHERE p.id=? AND p.state='OPEN' AND r.remaining>0 AND l.product_code=?
            """,actor(),id.toString(),required(label.value,64))==1,"条码不匹配或已复核");
        return success(true);
    }
    @PostMapping("/shipments")
    @SaCheckPermission({"erp:wms:fulfill","erp:trade:fulfill","erp:sales:list"})
    public ServerResponseEntity<?> ship(@RequestBody Shipping s){
        check(s.id!=null && s.pickId!=null,"缺少单号");
        String no=s.id.toString(), pick=s.pickId.toString(), carrier=required(s.carrier,60), tracking=required(s.trackingNo,80);
        var ids=db.queryForList("SELECT r.order_id FROM erp_pick_list p JOIN erp_stock_reservation r ON r.id=p.reservation_id WHERE p.id=?",String.class,pick);
        check(!ids.isEmpty(),"未找到拣货单");
        String order=ids.getFirst();
        int revision=db.queryForObject("SELECT revision FROM erp_trade_order WHERE id=? FOR UPDATE",Integer.class,order);
        if(!db.queryForList("SELECT id FROM erp_shipment WHERE id=? AND pick_id=? AND carrier=? AND tracking_no=? FOR UPDATE",no,pick,carrier,tracking).isEmpty())return success(no);
        var rows=db.queryForList("""
            SELECT r.id,r.remaining,r.line_id FROM erp_stock_reservation r JOIN erp_pick_list p ON r.id=p.reservation_id
            WHERE p.id=? AND p.state='CHECKED' AND r.remaining>0 FOR UPDATE
            """,pick);
        check(!rows.isEmpty(),"请先复核有效拣货单");
        var row=rows.getFirst();
        var move=new TradeLedger.Movement(((Number)row.get("line_id")).longValue(),((Number)row.get("remaining")).intValue(),null);
        db.update("INSERT INTO erp_shipment(id,pick_id,carrier,tracking_no) VALUES(?,?,?,?)",no,pick,carrier,tracking);
        ledger.move(Kind.SALE,order,new TradeLedger.Batch(s.id,revision,List.of(move),carrier+" "+tracking),false,actor(),user(),row.get("id").toString());
        db.update("UPDATE erp_pick_list SET state='SHIPPED' WHERE id=?",pick);
        db.update("INSERT INTO erp_notification(user_id,title,path) SELECT owner_id,CONCAT(order_no,' 已发货 · ',?),CONCAT('/trade/sales?orderId=',id) FROM erp_trade_order WHERE id=?",tracking,order);
        return success(no);
    }
    @PostMapping("/shipments/{id}/sign")
    @SaCheckPermission("erp:wms:fulfill")
    public ServerResponseEntity<?> sign(@PathVariable UUID id,@RequestBody Label label){
        check(db.update("UPDATE erp_shipment SET signed_at=NOW(),signed_by=? WHERE id=? AND signed_by IS NULL",required(label.value,80),id.toString())==1,"运单不存在或已签收");
        return success(true);
    }
}
