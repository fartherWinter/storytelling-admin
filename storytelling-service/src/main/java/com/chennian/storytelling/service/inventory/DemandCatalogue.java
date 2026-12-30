package com.chennian.storytelling.service.inventory;

import com.chennian.storytelling.common.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/** Only daily paid quantities cross from the shop into replenishment. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DemandCatalogue {
    private final JdbcTemplate db;

    public record Mapping(long skuId, long productId, long warehouseId, LocalDate effectiveFrom,
                          LocalDate completeFrom, LocalDate effectiveTo) {}
    public record Snapshot(String source, String skuCode, String productCode, String warehouseCode, String unit,
                           LocalDate effectiveFrom, LocalDate completeFrom, LocalDate cutoff, int[] sales,
                           List<DemandStudy.Week> scores, long mappingId) {}
    private record Source(String sku, String product, String warehouse, LocalDate from, LocalDate complete,
                          LocalDate created, long skuId) {}
    public record Page(List<Map<String,Object>> records, long total) {}

    /**
     * The all-warehouse alert set consists of existing positions plus assigned destinations.
     * Only an explicit target in the planning catalogue can reveal other, unassigned products.
     */
    public Page positions(boolean alerts, Long target, Long source, Long product, String keyword, int current, int size) {
        if ((!alerts && target == null) || current < 1 || size < 1 || size > 100) {
            throw new ServiceException("请选择目标仓并核对分页");
        }
        String key = Objects.toString(keyword, "").trim();
        String from = """
            FROM erp_product p
            JOIN (
                SELECT product_id, warehouse_id FROM erp_inventory
                UNION
                SELECT product_id,warehouse_id FROM erp_demand_mapping
                WHERE effective_from<=CURRENT_DATE AND (effective_to IS NULL OR effective_to>CURRENT_DATE)
                UNION
                SELECT product_id,CAST(? AS SIGNED) FROM erp_product WHERE ?=1
            ) t ON t.product_id=p.product_id
            JOIN erp_warehouse w ON w.id=t.warehouse_id AND w.status=1
            LEFT JOIN erp_inventory i ON i.product_id=p.product_id AND i.warehouse_id=w.id
            LEFT JOIN erp_inventory a ON a.product_id=p.product_id AND a.warehouse_id=?
            WHERE p.status=1 AND (? IS NULL OR w.id=?) AND (? IS NULL OR p.product_id=?)
              AND (LOCATE(?,p.product_code)>0 OR LOCATE(?,p.product_name)>0)
            """ + (alerts ? " AND (i.inventory_id IS NULL OR i.status IN ('1','2')) " : "");
        Object[] args = {target, alerts ? 0 : 1, source, target, target, product, product, key, key};
        long count = db.queryForObject("SELECT COUNT(*) " + from, Long.class, args);
        String fields = """
            SELECT p.product_id productId,p.product_code productCode,p.product_name productName,p.unit,
                p.min_stock minStock,p.max_stock maxStock,p.inventory_revision revision,
                w.id warehouseId,w.warehouse_name warehouseName,COALESCE(i.available_quantity,0) available,
                COALESCE(i.quantity,0) quantity, COALESCE(i.locked_quantity,0) lockedQuantity,
                COALESCE(a.available_quantity,0) sourceAvailable, IF(i.inventory_id IS NULL,1,0) missing,
                CASE WHEN i.inventory_id IS NULL OR i.status='1' THEN 'LOW'
                     WHEN i.status='2' THEN 'HIGH' ELSE 'NORMAL' END AS level
            """;
        String order = " ORDER BY available, p.product_id, w.id LIMIT " + size + " OFFSET " + (long)(current-1)*size;
        var records = db.queryForList(fields + from + order, args);
        records.forEach(row -> row.put("missing", ((Number) row.get("missing")).intValue() != 0));
        return new Page(records, count);
    }

    public List<Map<String,Object>> skus(String keyword) {
        String key = "%" + Objects.toString(keyword, "").trim() + "%";
        return db.queryForList("""
            SELECT s.id,s.sku_code skuCode,s.sku_name skuName,m.product_name productName,
                   DATE_ADD(DATE(s.create_time), INTERVAL 1 DAY) AS earliest
            FROM mall_product_sku s JOIN mall_product m ON m.id=s.product_id
            WHERE s.status=1 AND m.status=1 AND m.unit IN ('件','pcs')
              AND (s.sku_code LIKE ? OR s.sku_name LIKE ? OR m.product_name LIKE ?)
            ORDER BY s.id DESC LIMIT 50
            """, key, key, key);
    }

    private static final String MAPPINGS = """
        FROM erp_demand_mapping d
        JOIN mall_product_sku s ON s.id=d.sku_id
        JOIN mall_product m ON m.id=s.product_id
        JOIN erp_product p ON p.product_id=d.product_id
        JOIN erp_warehouse w ON w.id=d.warehouse_id
        """;
    private static final String ACTIVE = """
        s.status=1 AND m.status=1 AND p.status=1 AND w.status=1
        AND m.unit IN ('件','pcs') AND p.unit IN ('件','pcs')
        AND d.effective_from<=CURRENT_DATE AND (d.effective_to IS NULL OR d.effective_to>CURRENT_DATE)
        """;

    public List<Map<String,Object>> mappings(long product, long target) {
        return db.queryForList("""
            SELECT d.id,s.sku_code skuCode,s.sku_name skuName,d.effective_from effectiveFrom,
                   d.complete_from completeFrom,d.effective_to effectiveTo,
            """ + " CASE WHEN " + ACTIVE + " THEN 1 ELSE 0 END AS active " + MAPPINGS + """
            WHERE d.product_id=? AND d.warehouse_id=? ORDER BY d.effective_from DESC,d.id DESC
            """, product, target);
    }

    @Transactional
    public void map(long actor, Mapping request) {
        if (request.effectiveFrom == null || request.completeFrom == null ||
                request.effectiveTo != null && !request.effectiveTo.isAfter(request.effectiveFrom)) {
            throw new ServiceException("请核对采集日与映射生效区间");
        }
        // Every change for a SKU takes the same parent lock before checking the half-open interval.
        var enabled = db.queryForList("""
            SELECT s.id FROM mall_product_sku s JOIN mall_product m ON m.id=s.product_id
            JOIN erp_product p ON p.product_id=? JOIN erp_warehouse w ON w.id=?
            WHERE s.id=? AND s.status=1 AND m.status=1 AND p.status=1 AND w.status=1
              AND m.unit IN ('件','pcs') AND p.unit IN ('件','pcs') FOR UPDATE
            """, request.productId, request.warehouseId, request.skuId);
        if (enabled.isEmpty()) throw new ServiceException("SKU、商品或仓库未启用，或单位不是件（pcs）");
        if (!db.queryForList("""
            SELECT id FROM erp_demand_mapping WHERE sku_id=?
              AND (effective_to IS NULL OR effective_to>?) AND (? IS NULL OR effective_from<?) FOR UPDATE
            """, request.skuId, request.effectiveFrom, request.effectiveTo, request.effectiveTo).isEmpty()) {
            throw new ServiceException("该 SKU 的生效日期与已有映射重叠，请先结束原映射");
        }
        db.update("""
            INSERT INTO erp_demand_mapping(sku_id,product_id,warehouse_id,effective_from,complete_from,effective_to,created_by)
            VALUES(?,?,?,?,?,?,?)
            """, request.skuId, request.productId, request.warehouseId, request.effectiveFrom,
                request.completeFrom, request.effectiveTo, actor);
    }

    @Transactional
    public void end(long id, LocalDate until) {
        if (until == null || db.update("""
            UPDATE erp_demand_mapping SET effective_to=? WHERE id=? AND effective_from<?
                AND (effective_to IS NULL OR effective_to>?) AND ?>=CURRENT_DATE
            """, until, id, until, until, until) != 1) {
            throw new ServiceException("结束日须晚于生效日且不可覆盖过去的需求归属");
        }
    }

    public Snapshot snapshot(long mapping, long product, long target) {
        var source = db.query("""
            SELECT s.sku_code,p.product_code,w.warehouse_code,d.effective_from,d.complete_from,DATE(s.create_time),s.id
            """ + MAPPINGS + " WHERE d.id=? AND d.product_id=? AND d.warehouse_id=? AND " + ACTIVE,
                (rs, n) -> new Source(rs.getString(1),rs.getString(2),rs.getString(3),
                        rs.getDate(4).toLocalDate(),rs.getDate(5).toLocalDate(),rs.getDate(6).toLocalDate(),rs.getLong(7)),
                mapping, product, target);
        if (source.isEmpty()) throw new ServiceException("未找到当前商品与仓库的生效映射，请手填需求");
        Source s = source.getFirst();
        LocalDate cutoff = db.queryForObject("SELECT CURRENT_DATE", LocalDate.class);
        LocalDate known = Collections.max(List.of(s.from, s.complete, s.created.plusDays(1)));
        Map<LocalDate,Integer> paid = new HashMap<>();
        db.query("""
            SELECT DATE(o.payment_time),SUM(l.product_quantity)
            FROM mall_sub_order l JOIN mall_order o ON o.id=l.order_id
            WHERE l.product_sku_id=? AND o.status IN (1,2,3) AND o.payment_time>=? AND o.payment_time<?
            GROUP BY DATE(o.payment_time)
            """, rs -> { paid.put(rs.getDate(1).toLocalDate(), Math.toIntExact(rs.getLong(2))); },
                s.skuId, cutoff.minusDays(56), cutoff);
        int[] sales = series(cutoff, known, paid);
        return new Snapshot("mall", s.sku, s.product, s.warehouse, "件", s.from, s.complete,
                cutoff, sales, DemandStudy.evaluate(cutoff, sales), mapping);
    }

    static int[] series(LocalDate cutoff, LocalDate known, Map<LocalDate,Integer> paid) {
        int[] sales = new int[56];
        for (int i = 0; i < 56; i++) {
            LocalDate day = cutoff.minusDays(56 - i);
            sales[i] = day.isBefore(known) ? -1 : paid.getOrDefault(day, 0);
        }
        return sales;
    }
}
