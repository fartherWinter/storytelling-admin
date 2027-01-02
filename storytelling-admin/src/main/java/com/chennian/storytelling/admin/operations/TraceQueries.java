package com.chennian.storytelling.admin.operations;

import com.chennian.storytelling.common.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.*;

/**
 * Read-only cross-module evidence queries. Every link is resolved through an
 * immutable business number, UUID, or persisted foreign key; no fuzzy matching
 * is used for traceability.
 */
@Repository
@Profile({"acceptance", "business"})
@RequiredArgsConstructor
public class TraceQueries {
    private final JdbcTemplate db;

    private static void require(boolean ok, String message) {
        if (!ok) throw new ServiceException(message);
    }

    private static String marks(int size) {
        return String.join(",", Collections.nCopies(size, "?"));
    }

    private List<Map<String, Object>> in(String sql, Collection<?> values) {
        if (values.isEmpty()) return List.of();
        return db.queryForList(sql.replace("/*IN*/", marks(values.size())), values.toArray());
    }

    public Map<String, Object> quality(String code) {
        require(code != null && !code.isBlank() && code.length() <= 100, "请提供有效的追溯编号");
        var inspections = db.queryForList("""
            SELECT i.*,p.product_code,p.product_name,
                   o.order_no, j.due, j.state job_state
            FROM erp_ops_inspection i
            JOIN erp_product p ON p.product_id=i.product_id
            LEFT JOIN erp_trade_line l ON l.id=i.purchase_line
            LEFT JOIN erp_trade_order o ON o.id=l.order_id
            LEFT JOIN erp_ops_job j ON j.id=i.job_id
            WHERE i.id=? OR i.job_id=? OR i.lot=?
               OR o.id=? OR o.order_no=?
            ORDER BY i.created_at DESC
            """, code, code, code, code, code);
        require(!inspections.isEmpty(), "找不到质量追溯记录");

        var inspectionIds = inspections.stream().map(r -> Objects.toString(r.get("id"))).toList();
        var jobIds = inspections.stream().map(r -> r.get("job_id"))
                .filter(Objects::nonNull).map(Object::toString).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        var purchaseLines = inspections.stream().map(r -> r.get("purchase_line"))
                .filter(Objects::nonNull).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));

        var dispositions = in("""
            SELECT d.*,v.actor,u.user_name inspector
            FROM erp_ops_disposition d
            LEFT JOIN erp_ops_event v ON v.id=d.id
            LEFT JOIN sys_user u ON u.user_id=v.actor
            WHERE d.inspection_id IN (/*IN*/)
            ORDER BY d.recorded
            """, inspectionIds);

        var jobs = in("""
            SELECT j.id,j.qty,j.passed,j.scrapped,j.due,j.state,j.stage,
                   p.product_code,p.product_name,w.warehouse_name,b.revision
            FROM erp_ops_job j
            JOIN erp_ops_bom b ON b.id=j.bom_id
            JOIN erp_product p ON p.product_id=b.product_id
            JOIN erp_warehouse w ON w.id=j.warehouse_id
            WHERE j.id IN (/*IN*/)
            ORDER BY j.created_at
            """, jobIds);

        var moves = in("""
            SELECT s.business_no,s.job_id,s.action,s.product_id,s.qty,s.amount,s.lot,s.created_at,
                   p.product_code,p.product_name
            FROM erp_ops_stock s
            JOIN erp_product p ON p.product_id=s.product_id
            WHERE s.job_id IN (/*IN*/)
            ORDER BY s.created_at
            """, jobIds);

        var receipts = in("""
            SELECT m.business_no,m.entry_id,m.line_id,m.quantity,m.original_no,
                   o.order_no,o.kind,l.product_id,l.product_name,l.warehouse_name
            FROM erp_trade_movement m
            JOIN erp_trade_line l ON l.id=m.line_id
            JOIN erp_trade_order o ON o.id=l.order_id
            WHERE m.line_id IN (/*IN*/)
            ORDER BY m.business_no
            """, purchaseLines);

        var identifiers = new LinkedHashSet<String>();
        identifiers.add(code);
        identifiers.addAll(inspectionIds);
        identifiers.addAll(jobIds);
        moves.forEach(r -> identifiers.add(Objects.toString(r.get("business_no"), "")));
        receipts.forEach(r -> identifiers.add(Objects.toString(r.get("business_no"), "")));
        identifiers.removeIf(String::isBlank);
        var linkMarks = marks(identifiers.size());
        var links = db.queryForList("""
            SELECT source_no,target_no,relation,created_at
            FROM erp_document_link
            WHERE source_no IN (%s) OR target_no IN (%s)
            ORDER BY created_at
            """.formatted(linkMarks, linkMarks), join(identifiers, identifiers));

        boolean unresolved = inspections.stream().anyMatch(r -> {
            var state = Objects.toString(r.get("state"), "");
            return "PENDING".equals(state) || "QUARANTINE".equals(state);
        });
        var result = new LinkedHashMap<String, Object>();
        result.put("code", code);
        result.put("state", unresolved ? "待处理" : "已处置");
        result.put("inspections", inspections);
        result.put("dispositions", dispositions);
        result.put("jobs", jobs);
        result.put("receipts", receipts);
        result.put("movements", moves);
        result.put("links", links);
        return result;
    }

    private static Object[] join(Collection<?> first, Collection<?> second) {
        var values = new ArrayList<Object>(first.size() + second.size());
        values.addAll(first);
        values.addAll(second);
        return values.toArray();
    }

    public Map<String, Object> production(String jobId) {
        require(jobId != null && !jobId.isBlank() && jobId.length() <= 36, "请提供有效的工单号");
        var jobs = db.queryForList("""
            SELECT j.*,b.revision,p.product_code,p.product_name,w.warehouse_name
            FROM erp_ops_job j
            JOIN erp_ops_bom b ON b.id=j.bom_id
            JOIN erp_product p ON p.product_id=b.product_id
            JOIN erp_warehouse w ON w.id=j.warehouse_id
            WHERE j.id=?
            """, jobId);
        require(!jobs.isEmpty(), "找不到工单");
        var job = jobs.getFirst();
        var inspections = db.queryForList("""
            SELECT i.*,p.product_code,p.product_name
            FROM erp_ops_inspection i JOIN erp_product p ON p.product_id=i.product_id
            WHERE i.job_id=? ORDER BY i.created_at
            """, jobId);
        var reports = db.queryForList("""
            SELECT r.*,e.name employee,rt.title
            FROM erp_ops_report r
            JOIN erp_ops_employee e ON e.id=r.employee_id
            JOIN erp_ops_route rt ON rt.bom_id=? AND rt.seq=r.seq
            WHERE r.job_id=? ORDER BY r.seq
            """, job.get("bom_id"), jobId);
        var movements = db.queryForList("""
            SELECT s.*,p.product_code,p.product_name
            FROM erp_ops_stock s JOIN erp_product p ON p.product_id=s.product_id
            WHERE s.job_id=? ORDER BY s.created_at
            """, jobId);
        var charges = db.queryForList("""
            SELECT c.*,e.name employee
            FROM erp_ops_charge c JOIN erp_ops_employee e ON e.id=c.employee_id
            WHERE c.job_id=? ORDER BY c.created_at
            """, jobId);
        var costs = db.queryForList("""
            SELECT c.*,s.source source_state,v.id voucher,v.status voucher_status,v.period voucher_period
            FROM erp_fin_cost c
            JOIN erp_ops_stock os ON os.business_no=c.business_no
            LEFT JOIN erp_fin_source s ON s.source=CONCAT('I:',c.log_id)
            LEFT JOIN erp_fin_voucher v ON v.source=CONCAT('I:',c.log_id)
            WHERE os.job_id=? ORDER BY c.log_id
            """, jobId);
        var vouchers = db.queryForList("""
            SELECT v.id,v.source,v.period,v.status,v.memo
            FROM erp_fin_voucher v
            WHERE v.source=? OR v.source IN (
                SELECT CONCAT('I:',c.log_id)
                FROM erp_fin_cost c JOIN erp_ops_stock os ON os.business_no=c.business_no
                WHERE os.job_id=?
            ) OR v.source IN (
                SELECT CONCAT('LAB:',c.id) FROM erp_ops_charge c
                WHERE c.job_id=? AND c.kind='TIME'
            )
            ORDER BY v.id
            """, "WIP:" + jobId, jobId, jobId);
        var links = db.queryForList("""
            SELECT source_no,target_no,relation,created_at
            FROM erp_document_link
            WHERE source_no=? OR target_no IN (
                SELECT business_no FROM erp_ops_stock WHERE job_id=?
            )
            ORDER BY created_at
            """, jobId, jobId);
        var pendingSources = db.queryForObject("""
            SELECT
              (SELECT COUNT(*) FROM erp_ops_stock os
               JOIN erp_inventory_log il ON il.document_number=os.business_no
               LEFT JOIN erp_fin_source fs ON fs.source=CONCAT('I:',il.id)
               WHERE os.job_id=? AND fs.source IS NULL)
              + (SELECT COUNT(*) FROM erp_ops_charge c
                 LEFT JOIN erp_fin_source fs ON fs.source=CONCAT('LAB:',c.id)
                 WHERE c.job_id=? AND c.kind='TIME' AND c.state='APPROVED' AND fs.source IS NULL)
            """, Integer.class, jobId, jobId);
        boolean qualityPending = inspections.stream().anyMatch(r -> {
            var state = Objects.toString(r.get("state"), "");
            return "PENDING".equals(state) || "QUARANTINE".equals(state);
        });
        var result = new LinkedHashMap<String, Object>();
        result.put("job", job);
        result.put("state", qualityPending ? "质量待处理" : Objects.toString(job.get("state")));
        result.put("pendingSources", pendingSources);
        result.put("inspections", inspections);
        result.put("reports", reports);
        result.put("movements", movements);
        result.put("charges", charges);
        result.put("costs", costs);
        result.put("vouchers", vouchers);
        result.put("links", links);
        return result;
    }
}
