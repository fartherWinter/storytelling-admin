package com.chennian.storytelling.admin.commercial;

import com.chennian.storytelling.admin.trade.TradeOrders;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.Map;

import static com.chennian.storytelling.admin.commercial.Commercial.*;

/** One credit policy for hand-entered sales, contract releases and review retries. */
public final class TradePolicy {
    private TradePolicy() {}

    static Map<String,Object> credit(JdbcTemplate db,long customer) {
        return single(db.queryForList("""
                SELECT c.customer_id customerId,c.customer_name customerName,COALESCE(x.amount,c.credit_limit) creditLimit,
                       COALESCE(SUM(GREATEST(o.posted-o.settled,0)),0) outstanding,
                       COALESCE(SUM(IF(o.state IN ('APPROVED','PARTIAL'),
                            (SELECT SUM((l.quantity-l.fulfilled)*l.price) FROM erp_trade_line l
                             WHERE l.order_id=o.id AND l.revision=o.revision),0)),0) committed,
                       COALESCE(SUM(IF(o.state IN ('SUBMITTED','PENDING'),o.total,0)),0) pending
                FROM erp_customer c LEFT JOIN erp_customer_credit x ON x.customer_id=c.customer_id
                LEFT JOIN erp_trade_order o ON o.kind='SALE' AND o.partner_id=c.customer_id
                WHERE c.customer_id=? GROUP BY c.customer_id,c.customer_name,x.amount,c.credit_limit
                """,customer));
    }

    // Lock the customer before the first snapshot read. Pending orders reserve
    // credit separately so simultaneous submissions cannot both pass the limit.
    public static void checkCredit(JdbcTemplate db,long customer,BigDecimal amount) {
        lockCustomer(db,customer);
        var row=credit(db,customer);
        if (row.get("creditLimit")==null) return;
        var used=((BigDecimal)row.get("outstanding")).add((BigDecimal)row.get("committed"))
                .add((BigDecimal)row.get("pending"));
        check(used.add(amount).compareTo(new BigDecimal(row.get("creditLimit").toString()))<=0,
                "客户信用额度不足，请核对未结款、已审待发与待审金额");
    }

    /** Revision may change the explanation and payment terms, never the signed basis. */
    public static void checkRevision(JdbcTemplate db,TradeOrders.Order order, TradeOrders.Draft draft) {
        var source=order.kind()== TradeOrders.Kind.SALE ? "erp_sale_release" : "erp_rfq_award";
        if (db.queryForObject("SELECT COUNT(*) FROM "+source+" WHERE order_id=?",Integer.class,order.id())==0) return;
        var item=draft.lines().getFirst();
        check(draft.partnerId()==order.partnerId() && draft.deliveryOn().equals(order.deliveryOn())
                && draft.lines().size()==1 && db.queryForObject("""
                        SELECT COUNT(*) FROM erp_trade_line WHERE order_id=? AND revision=?
                        AND product_id=? AND warehouse_id=? AND quantity=? AND price=?
                        """,Integer.class,order.id(),order.revision(),item.productId(),item.warehouseId(),item.quantity(),item.price())==1,
                "合同订单须保留原往来单位、交期、商品、仓库、数量及价格；变更请先关闭原单");
    }
}
