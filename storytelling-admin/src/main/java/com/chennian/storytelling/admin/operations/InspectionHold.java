package com.chennian.storytelling.admin.operations;

import com.chennian.storytelling.common.exception.ServiceException;
import org.springframework.jdbc.core.JdbcTemplate;

/** Both paths hold the purchase order row before reading or changing its inspection queue. */
public final class InspectionHold {
    private InspectionHold() {}
    public static void check(JdbcTemplate db,long line,int remaining,int receiving) {
        long held=db.queryForObject("SELECT COALESCE(SUM(qty-passed-scrapped),0) FROM erp_ops_inspection WHERE purchase_line=?",Long.class,line);
        if (held+receiving>remaining) throw new ServiceException("该行有待检或隔离数量，请先在质量检验中处置");
    }
    public static void checkClose(JdbcTemplate db,String order) {
        if (db.queryForObject("""
                SELECT COUNT(*) FROM erp_ops_inspection i JOIN erp_trade_line l ON l.id=i.purchase_line
                WHERE l.order_id=? AND i.qty>i.passed+i.scrapped
                """,Long.class,order)>0) throw new ServiceException("请先处理此采购单的待检或隔离数量");
    }
}
