package com.chennian.storytelling.admin.operations;

import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.bean.dto.InventoryMovement;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.service.InventoryService;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Shared transactional command envelope. A committed command always has the same receipt on retry. */
abstract class Operations {
    @Autowired protected JdbcTemplate db;
    @Autowired private InventoryService inventory;
    protected static long actor() { return SecurityUtils.getUserId(); }
    protected static void require(boolean ok,String why) { if (!ok) throw new ServiceException(why); }
    protected static String uuid(String value) {
        try { return UUID.fromString(value).toString(); }
        catch (IllegalArgumentException | NullPointerException ex) { throw new ServiceException("请选择有效的关联单据"); }
    }
    record Input(JsonNode body) {
        String optional(String field,int limit) {
            var node=body.path(field);
            require(node.isValueNode()||node.isMissingNode(),"请核对输入格式");
            var s=node.asText("").strip();
            require(s.length()<=limit,"输入过长，最多 "+limit+" 字");
            return s;
        }
        String text(String field,int limit) {
            var s=optional(field,limit); require(!s.isBlank(),"请填写完整的必填项"); return s;
        }
        String id() { return ref("id"); }
        String ref(String field) { return uuid(text(field,36)); }
        String maybeRef(String field) { var s=optional(field,36); return s.isEmpty()?null:uuid(s); }
        BigDecimal number(String field,int decimals) {
            try {
                var value=new BigDecimal(text(field,24));
                require(value.signum()>=0 && value.scale()<=decimals && value.compareTo(new BigDecimal("100000000000"))<0,"金额、工时或数量超限");
                return value;
            } catch (NumberFormatException e) { throw new ServiceException("请填写有效数字"); }
        }
        BigDecimal money(String field) { return number(field,2); }
        int positive(String field) {
            var value=number(field,0);
            require(value.signum()>0 && value.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE))<=0,"请填写正整数");
            return value.intValueExact();
        }
        Long maybeKey(String field) { return optional(field,20).isEmpty()?null:key(field); }
        long key(String field) {
            try { var key=Long.parseLong(text(field,20)); require(key>0,"请先选择记录"); return key; }
            catch(NumberFormatException e) { throw new ServiceException("请选择有效的记录"); }
        }
        LocalDate date(String field) {
            try { return LocalDate.parse(text(field,10)); }
            catch (DateTimeParseException e) { throw new ServiceException("请填写有效日期"); }
        }
        LocalDateTime time(String field) {
            try { var t=LocalDateTime.parse(text(field,19).replace(' ','T')); require(t.getSecond()==0,"时间请精确到分钟"); return t; }
            catch (DateTimeParseException e) { throw new ServiceException("请填写日期与时分"); }
        }
        List<Input> rows(String field) {
            var items=body.path(field); require(items.isArray() && !items.isEmpty() && items.size()<=50,"明细需有 1 至 50 行");
            var rows=new ArrayList<Input>(); for(var item:items) rows.add(new Input(item)); return rows;
        }
    }
    interface Execute { void run(Input input); }
    protected ServerResponseEntity<?> commit(String action, JsonNode request, Execute execute) {
        var input=new Input(request); String id=input.id(), body=request.toString();
        require(body.length()<16000,"单据过大，请分批提交");
        db.update("INSERT INTO erp_ops_event(id,actor,action,payload) VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE id=id",id,actor(),action,body);
        var event=one("SELECT actor,action,payload,completed FROM erp_ops_event WHERE id=? FOR UPDATE",id);
        require(num(event,"actor")==actor() && action.equals(event.get("action")) && body.equals(event.get("payload")),"业务编号已用于其他操作");
        if (!Boolean.TRUE.equals(event.get("completed")) && !"1".equals(event.get("completed").toString())) {
            execute.run(input);
            db.update("UPDATE erp_ops_event SET completed=1 WHERE id=?",id);
        }
        return ServerResponseEntity.success(Map.of("id",id));
    }
    protected static long num(Map<String,Object> row,String field) { return ((Number)row.get(field)).longValue(); }
    protected static BigDecimal decimal(Map<String,Object> row,String field) { return new BigDecimal(row.get(field).toString()); }
    protected Map<String,Object> one(String sql,Object... args) {
        var rows=db.queryForList(sql,args); require(rows.size()==1,"记录不存在、状态已变化或已停用，请刷新"); return rows.getFirst();
    }
    protected int count(String sql,Object... args) { return db.queryForObject(sql,Integer.class,args); }
    protected List<Map<String,Object>> list(String sql,Object... args) { return db.queryForList(sql,args); }
    protected List<Map<String,Object>> products() { return list("SELECT product_id id,CONCAT(product_code,' · ',product_name) name FROM erp_product WHERE status=1 ORDER BY product_code"); }
    protected List<Map<String,Object>> warehouses() { return list("SELECT id,warehouse_name name FROM erp_warehouse WHERE status=1 ORDER BY id"); }
    protected List<Map<String,Object>> lots() {
        return list("""
            SELECT l.product_id,d.warehouse_id,l.batch_no lot,SUM(d.quantity) qty
            FROM erp_stock_lot l JOIN erp_stock_detail d ON d.lot_id=l.id
            WHERE d.quantity>0 GROUP BY l.product_id,d.warehouse_id,l.batch_no ORDER BY l.batch_no
            """);
    }
    protected List<Map<String,Object>> employees() { return list("SELECT id,CONCAT(code,' · ',name) name,skills FROM erp_ops_employee WHERE ended IS NULL AND hired<=CURRENT_DATE ORDER BY code"); }
    protected Map<String,Object> employee(String id) {
        return one("SELECT * FROM erp_ops_employee WHERE id=? AND ended IS NULL AND hired<=CURRENT_DATE FOR UPDATE",id);
    }
    protected void activeProject(String id) {
        if(id!=null) one("SELECT id FROM erp_ops_project WHERE id=? AND delivered IS NULL FOR UPDATE",id);
    }
    protected void selectLot(String number,long product,long warehouse,String lot,boolean receiving) {
        require(lot!=null && !lot.isBlank() && lot.length()<=64,"请选择有效批次（最多 64 字）");
        if(receiving) db.update("INSERT IGNORE INTO erp_stock_lot(product_id,batch_no) VALUES(?,?)",product,lot);
        require(db.update("""
            INSERT INTO erp_stock_instruction(business_no,product_id,warehouse_id,lot_id,actor_id,payload)
            SELECT ?,product_id,?,id,?,JSON_OBJECT('lot',batch_no) FROM erp_stock_lot WHERE product_id=? AND batch_no=?
            """,number,warehouse,actor(),product,lot)==1,"批次不存在，请核对仓库和商品");
    }
    protected void stock(Input input,String type,String job,long product,long warehouse,int qty,BigDecimal amount,String lot,String reason) {
        var number="OP:"+type+":"+job+":"+input.id();
        var movement=new InventoryMovement(number,product,warehouse,null,qty,reason,null);
        var direction=Set.of("R","F").contains(type)?InventoryMovement.Action.IN:InventoryMovement.Action.OUT;
        selectLot(number,product,warehouse,lot,direction==InventoryMovement.Action.IN);
        inventory.post(direction,List.of(movement),actor(),SecurityUtils.getUserName());
        db.update("INSERT INTO erp_ops_stock(business_no,job_id,action,product_id,qty,amount,lot) VALUES(?,?,?,?,?,?,?)",
                number,job,type,product,qty,amount,lot);
        db.update("INSERT IGNORE INTO erp_document_link(source_no,target_no,relation) VALUES(?,?,'库存收发')",job,number);
    }
}
