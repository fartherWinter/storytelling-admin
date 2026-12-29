package com.chennian.storytelling.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chennian.storytelling.bean.model.Product;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;
import java.util.Map;

/**
 * 产品数据访问层
 * @author chennian
 */
@Mapper
public interface ProductMapper extends BaseMapper<Product> {
    @Select("SELECT category_id AS categoryId, category_name AS categoryName FROM erp_product_category ORDER BY category_id")
    List<Map<String, Object>> categories();

    @Select("SELECT * FROM erp_product WHERE product_id = #{id} FOR UPDATE")
    Product lockProduct(@Param("id") Long productId);

    @Update("""
            UPDATE erp_inventory i INNER JOIN erp_product p ON p.product_id = i.product_id
            SET i.status = CASE WHEN i.available_quantity <= p.min_stock THEN '1'
                                WHEN i.available_quantity >= p.max_stock THEN '2' ELSE '0' END
            WHERE i.product_id = #{id}
            """)
    int refreshAlerts(@Param("id") Long productId);
    
    /**
     * 更新产品状态
     * 
     * @param productId 产品ID
     * @param status 状态
     * @return 结果
     */
    int updateStatus(@Param("productId") Long productId, @Param("status") String status);
}
