package com.chennian.storytelling.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.util.Map;

@Mapper
public interface SupplyChainPerformanceMapper {
    @Select("SELECT COUNT(*) AS totalOrders, " +
            "COALESCE(SUM(CASE WHEN status = '3' THEN 1 ELSE 0 END), 0) AS fulfilledOrders " +
            "FROM erp_sales_order WHERE status IN ('1','2','3')")
    Map<String, Object> selectSalesPerformance();

    @Select("SELECT AVG(TIMESTAMPDIFF(SECOND, create_time, actual_delivery_date) / 86400.0) " +
            "FROM erp_sales_order WHERE actual_delivery_date >= create_time AND status IN ('2','3')")
    BigDecimal selectAverageDeliveryDays();

    @Select("SELECT COUNT(*) AS deliveredOrders, " +
            "COALESCE(SUM(CASE WHEN actual_delivery_date <= expected_delivery_date THEN 1 ELSE 0 END), 0) AS onTimeOrders " +
            "FROM erp_purchase_order WHERE status = '3' " +
            "AND actual_delivery_date IS NOT NULL AND expected_delivery_date IS NOT NULL")
    Map<String, Object> selectSupplierPerformance();
}
