package com.chennian.storytelling.report.service.impl;

import com.chennian.storytelling.bean.model.ReportTemplate;
import com.chennian.storytelling.common.exception.ServiceException;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDate;
import java.util.*;

/** Closed set of business queries. Dates are inclusive and use the database calendar. */
final class TradeReports {
    static final Set<String> SOURCES=Set.of("purchase","sale","fulfillment","aging","turnover");
    private TradeReports() {}

    static List<Map<String,Object>> fetch(JdbcTemplate jdbc,ReportTemplate template,Map<String,Object> params) {
        String source=template.getDataSourceType();
        Map<String,Object> p=params==null?Map.of():params;
        if (!Set.of("from","to").containsAll(p.keySet())) throw new ServiceException("此报表仅支持日期筛选");
        LocalDate today=jdbc.queryForObject("SELECT CURRENT_DATE",LocalDate.class);
        LocalDate to=p.get("to")==null?today:LocalDate.parse(p.get("to").toString());
        LocalDate from=p.get("from")==null?("turnover".equals(source)?to.minusDays(29):LocalDate.of(1000,1,1))
                :LocalDate.parse(p.get("from").toString());
        if (from.isAfter(to)) throw new ServiceException("开始日期须早于或等于截止日期");
        LocalDate end=to.plusDays(1);
        if ("turnover".equals(source)) {
            template.setColumnConfig("商品编码,商品名称,仓库,期初数量,期末数量,出库件数,周转次数");
            return jdbc.queryForList("""
                    SELECT p.product_code 商品编码,p.product_name 商品名称,w.warehouse_name 仓库,
                      a.opening 期初数量,a.closing 期末数量,a.outbound 出库件数,
                      COALESCE(CAST(ROUND(a.outbound*2/NULLIF(a.opening+a.closing,0),3) AS CHAR),'—') 周转次数
                    FROM (SELECT product_id,warehouse_id,SUM(IF(operation_time<?,change_quantity,0)) opening,
                      SUM(change_quantity) closing,SUM(IF(operation_time>=? AND operation_type=2,-change_quantity,0)) outbound
                      FROM erp_inventory_log WHERE operation_time<? GROUP BY product_id,warehouse_id) a
                    JOIN erp_product p ON p.product_id=a.product_id JOIN erp_warehouse w ON w.id=a.warehouse_id ORDER BY 1,3
                    """,from,from,end);
        }
        if ("aging".equals(source)) {
            template.setColumnConfig("订单号,往来单位,方向,到期日,净履约,净核销,未结金额,逾期天数");
            return jdbc.queryForList("""
                    SELECT order_no 订单号,partner_name 往来单位,
                      IF((kind='SALE')=(posted>settled),'应收','应付') 方向,
                      due_on 到期日,posted 净履约,settled 净核销,ABS(posted-settled) 未结金额,
                      GREATEST(0,DATEDIFF(CURRENT_DATE,due_on)) 逾期天数
                    FROM erp_trade_order WHERE posted<>settled AND created_at>=? AND created_at<? ORDER BY due_on,order_no
                    """,from,end);
        }
        if ("fulfillment".equals(source)) {
            template.setColumnConfig("订单号,库存业务号,业务,商品,仓库,数量,金额,操作时间");
            return jdbc.queryForList("""
                    SELECT o.order_no 订单号,m.business_no 库存业务号,
                      IF(o.kind='PURCHASE',IF(m.original_no IS NULL,'采购入库','采购退货'),
                         IF(m.original_no IS NULL,'销售发货','销售退货')) 业务,
                      l.product_name 商品,l.warehouse_name 仓库,m.quantity 数量,
                      m.quantity*l.price 金额,e.created_at 操作时间
                    FROM erp_trade_movement m JOIN erp_trade_entry e ON e.id=m.entry_id
                    JOIN erp_trade_order o ON o.id=e.order_id JOIN erp_trade_line l ON l.id=m.line_id
                    WHERE e.created_at>=? AND e.created_at<? ORDER BY e.created_at,m.business_no
                    """,from,end);
        }
        template.setColumnConfig("订单号,往来单位,交付日,商品,仓库,数量,履约量,退货量,净金额");
        return jdbc.queryForList("""
                SELECT o.order_no 订单号,o.partner_name 往来单位,o.delivery_on 交付日,l.product_name 商品,
                l.warehouse_name 仓库,l.quantity 数量,l.fulfilled 履约量,l.returned 退货量,(l.fulfilled-l.returned)*l.price 净金额
                FROM erp_trade_order o JOIN erp_trade_line l ON o.id=l.order_id AND o.revision=l.revision
                WHERE o.kind=? AND o.created_at>=? AND o.created_at<? ORDER BY o.created_at,l.id
                """,source.toUpperCase(Locale.ROOT),from,end);
    }
}
