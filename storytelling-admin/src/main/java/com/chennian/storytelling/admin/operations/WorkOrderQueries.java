package com.chennian.storytelling.admin.operations;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.*;
import static com.chennian.storytelling.admin.operations.MaterialAvailability.*;

@Repository
@Profile({"acceptance","business"})
class WorkOrderQueries extends Operations {
    private static final String NEEDS="""
        SELECT n.*,p.product_name,p.product_code,COALESCE(s.available_quantity,0) available,
        COALESCE((SELECT SUM(t.quantity-t.fulfilled) FROM erp_trade_line t JOIN erp_trade_order o ON o.id=t.order_id
            AND o.revision=t.revision WHERE o.kind='PURCHASE' AND o.state IN %s
            AND t.product_id=n.product_id AND t.warehouse_id=j.warehouse_id AND o.delivery_on<=j.due),0) inbound,
        COALESCE((SELECT SUM(GREATEST(x.qty-x.issued,0)) FROM erp_ops_need x JOIN erp_ops_job earlier ON x.job_id=earlier.id
            WHERE x.product_id=n.product_id AND earlier.warehouse_id=j.warehouse_id AND earlier.state IN %s
            AND (earlier.due,earlier.created_at,earlier.id)<(j.due,j.created_at,j.id)),0) prior_need
        FROM erp_ops_need n JOIN erp_ops_job j ON j.id=n.job_id JOIN erp_product p ON p.product_id=n.product_id
        LEFT JOIN erp_inventory s ON s.product_id=n.product_id AND s.warehouse_id=j.warehouse_id
        """.formatted(OPEN_ORDERS,ACTIVE_JOBS);
    private static int shortage(Map<String,Object> row) {
        return MaterialAvailability.shortage(num(row,"qty"),num(row,"issued"),num(row,"available"),
                num(row,"inbound"),num(row,"prior_need"));
    }
    private static final String FROM_JOBS="""
        FROM erp_ops_job j JOIN erp_ops_bom b ON j.bom_id=b.id JOIN erp_product p ON p.product_id=b.product_id
        """;
    private static final String JOBS="""
        SELECT j.*,p.product_name,p.product_code,b.revision,w.warehouse_name,r.title,r.center_id,c.name center,e.name employee,
            r.minutes*j.qty planned_minutes,c.capacity,pr.name project,
            (SELECT SUM(n.price*n.issued) FROM erp_ops_need n WHERE n.job_id=j.id) material,
            COALESCE((SELECT SUM(a.amount) FROM erp_ops_charge a WHERE a.job_id=j.id AND a.state='APPROVED'),0) labor
        """+FROM_JOBS+"""
        JOIN erp_warehouse w ON w.id=j.warehouse_id JOIN erp_ops_route r ON r.bom_id=j.bom_id AND r.seq=j.stage
        JOIN erp_ops_center c ON c.id=r.center_id LEFT JOIN erp_ops_project pr ON pr.id=j.project_id
        LEFT JOIN erp_ops_employee e ON e.id=j.employee_id
        """;
    private static final String REPORTS="SELECT a.*,r.title,e.name FROM erp_ops_report a JOIN erp_ops_job j ON a.job_id=j.id JOIN erp_ops_route r ON r.bom_id=j.bom_id AND r.seq=a.seq JOIN erp_ops_employee e ON e.id=a.employee_id";
    private static final String MOVES="SELECT s.*,p.product_name FROM erp_ops_stock s JOIN erp_product p ON p.product_id=s.product_id WHERE s.action<>'M'";
    private static final String DEVICES="SELECT id,name,center_id,state FROM erp_ops_device ORDER BY name";
    private Map<String,Object> planOptions(){
        return Map.of("warehouses",warehouses(),"projects",list("SELECT id,name FROM erp_ops_project WHERE delivered IS NULL"),
                "boms",list("SELECT b.id,CONCAT(p.product_code,' · ',p.product_name,' / V',b.revision) name FROM erp_ops_bom b JOIN erp_product p ON p.product_id=b.product_id WHERE b.active=1 AND p.status=1"));
    }
    Map<String,Object> jobs() {
        var needs=list(NEEDS+" ORDER BY j.due,p.product_code"); needs.forEach(r->r.put("shortage",shortage(r)));
        var result=new LinkedHashMap<>(planOptions());
        result.put("needs",needs);result.put("employees",employees());result.put("lots",lots());
        result.put("devices",list(DEVICES));
        result.put("rows",list(JOBS+" ORDER BY j.created_at DESC"));
        result.put("reports",list(REPORTS+" ORDER BY a.reported DESC"));
        result.put("moves",list(MOVES+" ORDER BY s.created_at DESC"));
        return result;
    }
    record Page(int total,List<Map<String,Object>> rows) {}
    Page page(int page,int size,String keyword,String state,boolean shop){
        require(page>0&&size>=1&&size<=100&&keyword.length()<=100,"请检查页码、每页条数和检索条件");
        require(Set.of("","PLAN","READY","RUNNING","INSPECT","DONE","CANCELLED").contains(state),"无效的工单状态");
        var args=new ArrayList<Object>();
        String where=shop?" WHERE j.state NOT IN ('PLAN','CANCELLED')":" WHERE 1=1";
        if(!state.isEmpty()){where+=" AND j.state=?";args.add(state);}
        if(!keyword.isBlank()){
            where+=" AND (LOCATE(?,j.id)>0 OR LOCATE(?,p.product_code)>0 OR LOCATE(?,p.product_name)>0)";
            args.addAll(Collections.nCopies(3,keyword.strip()));
        }
        int total=count("SELECT COUNT(*) "+FROM_JOBS+where,args.toArray());
        args.add(size);args.add((long)(page-1)*size);
        var rows=list(JOBS+where+" ORDER BY j.created_at DESC,j.id DESC LIMIT ? OFFSET ?",args.toArray());
        var gaps=new HashMap<String,Integer>();
        if(!rows.isEmpty()&&!shop){
            var ids=rows.stream().map(r->r.get("id")).toArray();
            String marks=String.join(",",Collections.nCopies(ids.length,"?"));
            for(var need:list(NEEDS+" WHERE n.qty>n.issued AND n.job_id IN ("+marks+")",ids)){
                if(shortage(need)>0)gaps.merge((String)need.get("job_id"),1,Integer::sum);
            }
        }
        if(!shop)rows.forEach(r->r.put("gaps",gaps.getOrDefault(r.get("id"),0)));
        return new Page(total,rows);
    }
    record Detail(Map<String,Object> job,List<Map<String,Object>> needs,List<Map<String,Object>> reports,List<Map<String,Object>> moves) {}
    Detail detail(UUID id){
        String key=id.toString();
        var row=one(JOBS+" WHERE j.id=?",key);
        var needs=list(NEEDS+" WHERE n.job_id=? ORDER BY p.product_code",key);
        needs.forEach(n->n.put("shortage",shortage(n)));
        return new Detail(row,needs,list(REPORTS+" WHERE a.job_id=? ORDER BY a.reported DESC",key),
                list(MOVES+" AND s.job_id=? ORDER BY s.created_at DESC",key));
    }
    List<Map<String,Object>> purchases(UUID id){
        return list("""
            SELECT n.product_id,o.id order_id,o.order_no,o.delivery_on,o.state,
                   IF(o.id=r.order_id,1,0) linked,l.quantity-l.fulfilled remaining
            FROM erp_ops_job j JOIN erp_ops_need n ON j.id=n.job_id
            LEFT JOIN erp_purchase_request r ON r.id=n.purchase_id
            JOIN erp_trade_line l ON l.product_id=n.product_id AND l.warehouse_id=j.warehouse_id
            JOIN erp_trade_order o ON o.id=l.order_id AND o.revision=l.revision
            WHERE j.id=? AND o.kind='PURCHASE' AND
              (o.id=r.order_id OR (o.state IN %s AND l.quantity>l.fulfilled))
            ORDER BY o.delivery_on,o.id
            """.formatted(OPEN_ORDERS),id.toString());
    }
    Map<String,Object> options(String group){
        return switch(group){
            case "plan"->planOptions();
            case "dispatch"->Map.of("devices",list(DEVICES),"employees",employees());
            case "issue"->Map.of("lots",lots());
            default->throw new com.chennian.storytelling.common.exception.ServiceException("请选择工单操作");
        };
    }
    Map<String,Object> schedule(){
        String active=" WHERE j.state IN "+ACTIVE_JOBS;
        var now=db.queryForObject("SELECT NOW(3)",LocalDateTime.class);
        var jobs=list("SELECT j.id,j.qty,j.bom_id,j.stage,CAST(j.created_at AS CHAR) created_at,j.due,j.state,j.warehouse_id,j.device_id,p.product_name,p.product_code "+FROM_JOBS+active);
        var demands=db.query("""
            SELECT n.job_id,CONCAT(n.product_id,':',j.warehouse_id),p.product_name,n.qty,n.issued,
                   COALESCE(s.available_quantity,0),j.due,n.child_id IS NOT NULL
            FROM erp_ops_need n JOIN erp_ops_job j ON j.id=n.job_id JOIN erp_product p ON p.product_id=n.product_id
            LEFT JOIN erp_inventory s ON s.product_id=n.product_id AND s.warehouse_id=j.warehouse_id
            WHERE j.state IN %s AND n.qty>n.issued ORDER BY j.due,j.created_at,j.id,n.product_id
            """.formatted(ACTIVE_JOBS),(r,i)->new Demand(r.getString(1),r.getString(2),r.getString(3),
                r.getLong(4),r.getLong(5),r.getLong(6),r.getDate(7).toLocalDate(),r.getBoolean(8)));
        var receipts=db.query("""
            SELECT CONCAT(l.product_id,':',l.warehouse_id),o.delivery_on,SUM(l.quantity-l.fulfilled)
            FROM erp_trade_line l JOIN erp_trade_order o ON o.id=l.order_id AND o.revision=l.revision
            WHERE o.kind='PURCHASE' AND o.state IN %s AND l.quantity>l.fulfilled
              AND EXISTS (SELECT 1 FROM erp_ops_need n JOIN erp_ops_job j ON j.id=n.job_id
                  WHERE j.state IN %s AND n.qty>n.issued AND n.product_id=l.product_id AND j.warehouse_id=l.warehouse_id)
            GROUP BY l.product_id,l.warehouse_id,o.delivery_on ORDER BY o.delivery_on
            """.formatted(OPEN_ORDERS,ACTIVE_JOBS),(r,i)->new Receipt(r.getString(1),r.getDate(2).toLocalDate(),r.getLong(3)));
        return Map.of("jobs",jobs,"needs",readiness(now.toLocalDate(),demands,receipts),
                "asOf",now.toString(),"devices",list(DEVICES),
                "centers",list("SELECT id,name,capacity FROM erp_ops_center"),
                "steps",list("SELECT r.* FROM erp_ops_route r WHERE EXISTS (SELECT 1 FROM erp_ops_job j"+active+" AND j.bom_id=r.bom_id) ORDER BY r.seq"));
    }
    record Supply(int shortage,String purchase,String child,String bom) {}
    Supply supply(String job,long product) {
        var row=one(NEEDS+" WHERE n.job_id=? AND n.product_id=?",job,product);
        return new Supply(shortage(row),(String)row.get("purchase_id"),(String)row.get("child_id"),(String)row.get("source_bom"));
    }
}
