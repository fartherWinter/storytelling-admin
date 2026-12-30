package com.chennian.storytelling.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chennian.storytelling.bean.model.Inventory;
import com.chennian.storytelling.bean.model.Warehouse;
import com.chennian.storytelling.bean.vo.mall.InventoryStatisticsVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;
import java.util.List;

/**
 * 库存数据访问层
 * @author chennian
 */
@Mapper
public interface InventoryMapper extends BaseMapper<Inventory> {
    IPage<Inventory> stockPage(IPage<Inventory> page, @Param("filter") Inventory filter);

    List<Inventory> stockWarnings();

    @Select("SELECT COALESCE(SUM(quantity), 0) FROM erp_inventory WHERE product_id = #{id}")
    Integer totalStock(@Param("id") Long productId);

    @Select("""
            SELECT COALESCE(SUM(i.quantity),0) AS total_quantity,
                   COALESCE(SUM(i.quantity * p.purchase_price),0) AS total_value,
                   COUNT(DISTINCT i.product_id) AS product_count,
                   COUNT(CASE WHEN i.status IN ('1','2') THEN 1 END) AS warning_count
            FROM erp_inventory i JOIN erp_product p ON p.product_id = i.product_id
            """)
    InventoryStatisticsVO stockStatistics();

    @Insert("""
            INSERT INTO erp_inventory_operation (business_no, request_body, operator_id)
            VALUES (#{number}, #{body}, #{userId})
            ON DUPLICATE KEY UPDATE business_no = business_no
            """)
    void claim(@Param("number") String businessNo, @Param("body") String requestBody, @Param("userId") Long userId);

    @Select("""
            SELECT affected_rows FROM erp_inventory_operation
            WHERE business_no = #{number} AND BINARY request_body = BINARY #{body} AND operator_id = #{userId}
            FOR UPDATE
            """)
    Integer previousResult(@Param("number") String businessNo, @Param("body") String requestBody, @Param("userId") Long userId);

    @Update("UPDATE erp_inventory_operation SET affected_rows = #{rows} WHERE business_no = #{number} AND affected_rows = 0")
    int finish(@Param("number") String businessNo, @Param("rows") int rows);

    @Select("SELECT * FROM erp_warehouse WHERE id = #{id} AND status = 1 FOR SHARE")
    Warehouse activeWarehouse(@Param("id") Long warehouseId);

    @Select("SELECT * FROM erp_inventory WHERE product_id = #{product} AND warehouse_id = #{warehouse} FOR UPDATE")
    Inventory lockStock(@Param("product") Long productId, @Param("warehouse") Long warehouseId);

    @Select("SELECT inventory_revision FROM erp_product WHERE product_id=#{id} FOR UPDATE")
    long lockedRevision(long id);

    @Update("UPDATE erp_product SET inventory_revision=inventory_revision+1 WHERE product_id=#{id}")
    int advanceRevision(long id);

    @Insert("""
            INSERT INTO erp_inventory_event(product_id,revision,business_no)
            SELECT product_id,inventory_revision,#{number} FROM erp_product WHERE product_id=#{product}
            """)
    int appendEvent(@Param("product") long product, @Param("number") String number);

    @Insert("""
            INSERT INTO domain_event_outbox(product_id,revision)
            SELECT product_id,inventory_revision FROM erp_product WHERE product_id=#{id}
            """)
    int enqueue(long id);

    @Select("""
            SELECT id FROM erp_transfer_plan WHERE business_no=#{line.businessNo} AND owner_id=#{actor}
            AND state='EXECUTING' AND product_id=#{line.productId} AND source_id=#{line.warehouseId}
            AND target_id=#{line.targetWarehouseId} AND quantity=#{line.quantity} FOR UPDATE
            """)
    String approved(@Param("line") com.chennian.storytelling.bean.dto.InventoryMovement line, @Param("actor") long actor);
    
    /**
     * 更新产品库存数量（带乐观锁）
     * 
     * @param productId 产品ID
     * @param quantity 变动数量（正数增加，负数减少）
     * @param version 版本号
     * @return 更新成功返回1，否则返回0
     */
    int updateInventoryQuantityWithVersion(@Param("productId") Long productId, 
                                         @Param("quantity") Integer quantity,
                                         @Param("version") Integer version);
    
    /**
     * 锁定产品库存（用于下单）
     * 
     * @param productId 产品ID
     * @param quantity 锁定数量
     * @param orderId 订单ID
     * @param expireTime 锁定过期时间
     * @return 锁定成功返回1，否则返回0
     */
    int lockInventory(@Param("productId") Long productId,
                     @Param("quantity") Integer quantity,
                     @Param("orderId") Long orderId,
                     @Param("expireTime") Date expireTime);
    
    /**
     * 解锁产品库存
     * 
     * @param orderId 订单ID
     * @return 解锁成功的记录数
     */
    int unlockInventory(@Param("orderId") Long orderId);
    
    /**
     * 清理过期的库存锁定
     * 
     * @param now 当前时间
     * @return 清理的记录数
     */
    int cleanExpiredLocks(@Param("now") Date now);
    
    /**
     * 获取产品当前可用库存（总库存 - 锁定库存）
     * 
     * @param productId 产品ID
     * @return 当前可用库存数量
     */
    Integer getAvailableStock(@Param("productId") Long productId);
    
    /**
     * 批量更新产品库存
     * 
     * @param items 库存更新项列表，每项包含productId和quantity
     * @return 更新成功的记录数
     */
    int batchUpdateInventory(@Param("items") List<Inventory> items);
    
    /**
     * 查询库存预警列表（支持分页）
     * 
     * @param page 分页参数
     * @param warningThreshold 预警阈值
     * @return 库存预警列表
     */
    IPage<Inventory> selectWarningInventory(IPage<Inventory> page, @Param("warningThreshold") Integer warningThreshold);
    
    /**
     * 查询库存变动历史记录（支持分页）
     * 
     * @param page 分页参数
     * @param productId 产品ID
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @return 库存历史记录列表
     */
    IPage<Inventory> selectInventoryHistory(IPage<Inventory> page,
                                          @Param("productId") Long productId,
                                          @Param("startTime") Date startTime,
                                          @Param("endTime") Date endTime);
    
    /**
     * 插入库存变动记录
     * 
     * @param record 变动记录
     * @return 插入成功返回1
     */
    int insertInventoryRecord(@Param("record") Inventory record);
    
    /**
     * 批量插入库存记录
     * 
     * @param records 记录列表
     * @return 插入成功的记录数
     */
    int batchInsertInventoryRecords(@Param("records") List<Inventory> records);
}
