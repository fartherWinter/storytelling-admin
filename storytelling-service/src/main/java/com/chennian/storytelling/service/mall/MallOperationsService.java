package com.chennian.storytelling.service.mall;

import com.chennian.storytelling.common.exception.ServiceException;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Back-office projections. Never expose the buyer account, address or login records here. */
@Service
@Profile("mall-core")
public class MallOperationsService {
    private final JdbcTemplate db;

    public MallOperationsService(JdbcTemplate db) { this.db = db; }

    public record Page(List<Map<String,Object>> records, long total) {}
    public record Filter(String keyword, String status, int current, int size, Long categoryId, boolean negative) {}
    public record Category(String code, String name, int status) {}
    public record Product(String name, Long categoryId, String unit, String description, int status) {}

    static void check(boolean valid, String message) {
        if (!valid) throw new ServiceException(message);
    }

    static String text(String value, int max) {
        check(value != null && !value.isBlank() && value.strip().length() <= max, "请填写 1 至 " + max + " 字的有效内容");
        return value.strip();
    }

    // All SQL fragments come from the fixed projections below. Searches use literal substrings.
    private Page page(String columns, String tables, String keywordColumns, String statusColumn,
                      String extra, Filter filter, Object... params) {
        check(filter.current > 0 && filter.size > 0 && filter.size <= 100, "分页参数错误");
        StringBuilder sql = new StringBuilder(tables).append(" WHERE 1=1 ").append(extra);
        var args = new ArrayList<>(List.of(params));
        if (filter.keyword != null && !filter.keyword.isBlank()) {
            sql.append(" AND INSTR(CONCAT_WS(' ',").append(keywordColumns).append("), ?) > 0");
            args.add(text(filter.keyword, 200));
        }
        if (filter.status != null && !filter.status.isBlank() && !filter.status.equals("OPEN")) {
            sql.append(" AND ").append(statusColumn).append("=?");
            args.add(filter.status);
        }
        Long total = db.queryForObject("SELECT COUNT(*) " + sql, Long.class, args.toArray());
        args.add(filter.size);
        args.add((filter.current - 1L) * filter.size);
        return new Page(db.queryForList("SELECT " + columns + " " + sql + " ORDER BY id DESC LIMIT ? OFFSET ?",
                args.toArray()), total);
    }

    public Map<String,Object> summary() {
        return db.queryForMap("""
            SELECT (SELECT COUNT(*) FROM mall_order o WHERE o.status=1 AND NOT EXISTS
                     (SELECT 1 FROM mall_aftercare a WHERE a.reserved_order_id=o.id)) AS pendingShipment,
                   (SELECT COUNT(*) FROM mall_product_review WHERE status=0) AS pendingReview,
                   (SELECT COUNT(*) FROM mall_aftercare WHERE state IN ('PENDING','RECEIVING','REFUNDING','REPLACING')) AS pendingReturn,
                   (SELECT COUNT(*) FROM mall_product_sku WHERE status=1) AS skuCount
            """);
    }

    public List<Map<String,Object>> categories() {
        return db.queryForList("""
            SELECT c.id,c.category_code AS code,c.category_name AS name,c.status,
                (SELECT COUNT(*) FROM mall_product p WHERE p.category_id=c.id) AS productCount
            FROM mall_category c ORDER BY c.sort,c.id DESC
            """);
    }

    @Transactional
    public void saveCategory(Long id, Category category) {
        String name = text(category.name, 100);
        int status = category.status;
        check(status == 0 || status == 1, "分类状态错误");
        if (id == null) {
            db.update("INSERT INTO mall_category(category_code,category_name,status) VALUES(?,?,?)",
                    text(category.code, 64), name, status);
        } else {
            check(db.update("UPDATE mall_category SET category_name=?,status=? WHERE id=?", name, status, id) == 1,
                    "分类不存在");
            db.update("UPDATE mall_product SET category_name=? WHERE category_id=?", name, id);
        }
    }

    public Page products(Filter f) {
        return page("""
                p.id AS id,p.product_name AS name,p.product_code AS code,c.category_name AS categoryName,
                p.category_id AS categoryId,c.status AS categoryStatus,p.unit,p.status,p.sale_price AS price,
                p.stock,p.description,(SELECT COUNT(*) FROM mall_product_sku s WHERE s.product_id=p.id) AS skuCount
                """, "FROM mall_product p JOIN mall_category c ON c.id=p.category_id",
                "p.product_name,p.product_code", "p.status", f.categoryId == null ? "" : " AND p.category_id=?",
                f, f.categoryId == null ? new Object[0] : new Object[]{f.categoryId});
    }

    @Transactional
    public void saveProduct(long id, Product input) {
        check(input.status == 0 || input.status == 1, "商品状态错误");
        check(db.update("""
            UPDATE mall_product p JOIN mall_category c ON c.id=?
            SET p.product_name=?,p.category_id=c.id,p.category_name=c.category_name,p.unit=?,p.description=?,p.status=?
            WHERE p.id=? AND (c.status=1 OR ?=0)
            """, input.categoryId, text(input.name, 200), text(input.unit, 32), input.description,
                input.status, id, input.status) == 1, "商品不存在或分类已停用");
    }

    public List<Map<String,Object>> skus(long id) {
        return db.queryForList("""
            SELECT id,sku_code AS code,sku_name AS name,sku_attributes AS attributes,status,
                sale_price AS price,stock,is_default AS isDefault FROM mall_product_sku
            WHERE product_id=? ORDER BY is_default DESC,id
            """, id);
    }

    private static final String ORDER_FIELDS = """
        o.id AS id,o.order_sn AS orderNo,o.status,o.total_amount AS amount,o.pay_amount AS paid,
        o.create_time AS createdAt,o.payment_time AS paidAt,o.delivery_time AS shippedAt,o.receive_time AS receivedAt,
        s.product_name AS productName,s.product_quantity AS quantity,s.product_price AS unitPrice,
        k.sku_code AS skuCode,k.sku_name AS skuName,a.id AS caseId,a.kind,a.state AS caseState,a.amount AS refund
        """;
    private static final String ORDER_TABLES = """
        FROM mall_order o JOIN mall_sub_order s ON s.order_id=o.id
        LEFT JOIN mall_product_sku k ON k.id=s.product_sku_id
        LEFT JOIN mall_aftercare a ON a.reserved_order_id=o.id
        """;
    private static final String SEARCH_ORDER = "o.order_sn,s.product_name,k.sku_code,k.sku_name";

    public Page orders(Filter f) {
        return page(ORDER_FIELDS, ORDER_TABLES, SEARCH_ORDER, "o.status",
                "1".equals(f.status) ? " AND a.id IS NULL" : "", f);
    }

    public Map<String,Object> detail(long id) {
        var records = db.queryForList("SELECT " + ORDER_FIELDS + ORDER_TABLES + " WHERE o.id=?", id);
        check(records.size() == 1, "未找到订单");
        return Map.of("order", records.getFirst(),
                "events", db.queryForList("""
                    SELECT e.id,e.action,e.case_id AS caseId,e.actor_id AS actor,e.memo,e.carrier,
                           e.tracking_no AS trackingNo,e.refund_ref AS refundRef,e.created_at AS createdAt,
                           a.kind,a.amount
                    FROM mall_order_event e LEFT JOIN mall_aftercare a ON a.id=e.case_id
                    WHERE e.order_id=? ORDER BY e.id
                    """, id));
    }

    public Page returns(Filter f) {
        return page("""
                a.id AS id,a.order_id AS orderId,o.order_sn AS orderNo,a.kind,a.state,a.amount,a.reason,
                a.created_at AS createdAt,s.product_name AS productName,s.product_quantity AS quantity,
                k.sku_code AS skuCode,k.sku_name AS skuName
                """, """
                FROM mall_aftercare a JOIN mall_order o ON o.id=a.order_id
                JOIN mall_sub_order s ON s.order_id=o.id LEFT JOIN mall_product_sku k ON k.id=s.product_sku_id
                """, SEARCH_ORDER + ",a.reason", "a.state",
                "OPEN".equals(f.status) ? " AND a.state IN ('PENDING','RECEIVING','REFUNDING','REPLACING')" : "", f);
    }

    public Page reviews(Filter f) {
        return page("""
                r.id AS id,r.order_id AS orderId,o.order_sn AS orderNo,p.product_name AS productName,
                r.rating,r.content,r.like_count AS likes,r.status,r.audit_remark AS remark,
                r.merchant_reply AS reply,r.create_time AS createdAt
                """, """
                FROM mall_product_review r JOIN mall_order o ON o.id=r.order_id
                JOIN mall_product p ON p.id=r.product_id
                """, "o.order_sn,p.product_name,r.content", "r.status", f.negative ? " AND r.rating<=2" : "", f);
    }

    public void reply(long reviewId, String content) {
        check(db.update("""
            UPDATE mall_product_review SET merchant_reply=?,merchant_reply_time=NOW(),reply_count=1
            WHERE id=? AND status=1 AND merchant_reply IS NULL
            """, text(content, 2000), reviewId) == 1, "评价未通过审核或已回复");
    }

    public Page reconciliation(Filter f) {
        return page("""
                k.id AS id,k.sku_code AS skuCode,k.sku_name AS skuName,k.stock AS mallStock,
                p.product_id AS productId,p.product_name AS productName,p.product_code AS productCode,
                w.id AS warehouseId,w.warehouse_name AS warehouseName,COALESCE(i.available_quantity,0) AS available,
                k.stock-COALESCE(i.available_quantity,0) AS difference
                """, """
                FROM erp_demand_mapping m JOIN mall_product_sku k ON k.id=m.sku_id
                JOIN erp_product p ON p.product_id=m.product_id JOIN erp_warehouse w ON w.id=m.warehouse_id
                LEFT JOIN erp_inventory i ON i.product_id=m.product_id AND i.warehouse_id=m.warehouse_id
                """, "k.sku_code,k.sku_name,p.product_code,p.product_name,w.warehouse_name",
                "(k.stock<>COALESCE(i.available_quantity,0))",
                " AND m.effective_from<=CURRENT_DATE AND (m.effective_to IS NULL OR m.effective_to>CURRENT_DATE)", f);
    }

    public Map<String,Object> analytics(int days) {
        check(days > 0 && days <= 90, "分析区间须在 1 至 90 天内");
        LocalDate today = db.queryForObject("SELECT CURRENT_DATE", LocalDate.class);
        LocalDate start = today.minusDays(days - 1L);
        LocalDate end = today.plusDays(1);
        var sales = db.queryForMap("""
            SELECT COUNT(*) AS orders,COALESCE(SUM(o.pay_amount),0) AS revenue,COALESCE(ROUND(AVG(o.pay_amount),2),0) AS average,
                   COALESCE(SUM(a.amount),0) AS refunds,COUNT(a.id) AS refundOrders,
                   COUNT(o.delivery_time) AS shipped,ROUND(AVG(TIMESTAMPDIFF(MINUTE,o.payment_time,o.delivery_time)),1) AS minutes,
                   COALESCE(SUM(TIMESTAMPDIFF(SECOND,o.payment_time,o.delivery_time)<=86400),0) AS shippedWithinDay
            FROM mall_order o LEFT JOIN mall_aftercare a ON a.reserved_order_id=o.id AND a.state='REFUNDED'
            WHERE o.payment_time>=? AND o.payment_time<? AND o.status IN (1,2,3)
            """, start, end);
        var reviews = db.queryForMap("""
            SELECT COUNT(*) AS total,ROUND(AVG(rating),2) AS rating,COALESCE(SUM(rating<=2),0) AS negative
            FROM mall_product_review WHERE create_time>=? AND create_time<?
            """, start, end);
        var ranking = db.queryForList("""
            SELECT s.product_id AS id,MAX(s.product_name) AS name,SUM(s.product_quantity) AS quantity,
                   SUM(s.total_amount) AS amount
            FROM mall_order o JOIN mall_sub_order s ON s.order_id=o.id
            WHERE o.payment_time>=? AND o.payment_time<? AND o.status IN (1,2,3)
            GROUP BY s.product_id ORDER BY amount DESC,id LIMIT 10
            """, start, end);
        var daily = db.queryForList("""
            SELECT DATE(payment_time) AS day,COUNT(*) AS orders,SUM(pay_amount) AS revenue
            FROM mall_order WHERE payment_time>=? AND payment_time<? AND status IN (1,2,3)
            GROUP BY DATE(payment_time) ORDER BY day
            """, start, end);
        return Map.of("sales", sales, "reviews", reviews, "ranking", ranking, "daily", daily, "start", start, "end", today);
    }
}
