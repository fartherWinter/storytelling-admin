package com.chennian.storytelling.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chennian.storytelling.bean.model.Customer;
import com.chennian.storytelling.bean.vo.CustomerFollowupVO;
import com.chennian.storytelling.bean.vo.CustomerStatisticsVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;
import java.util.Map;

/**
 * 客户数据访问层
 * @author chennian
 */
@Mapper
public interface CustomerMapper extends BaseMapper<Customer> {
    @Select("""
            SELECT COUNT(*) AS total_customers,
                   COUNT(CASE WHEN status = 1 THEN 1 END) AS active_customers,
                   COUNT(CASE WHEN create_time >= DATE_FORMAT(CURRENT_DATE, '%Y-%m-01')
                               AND create_time <= NOW() THEN 1 END) AS new_customers_this_month
            FROM erp_customer
            """)
    CustomerStatisticsVO statistics();

    @Select("""
            SELECT CASE customer_type WHEN '1' THEN '个人' WHEN '2' THEN '企业' WHEN '3' THEN '政府'
                        WHEN '4' THEN '其他' ELSE '未分类' END AS label, COUNT(*) AS amount
            FROM erp_customer GROUP BY label
            """)
    List<Map<String, Object>> typeCounts();

    @Select("""
            SELECT COALESCE(NULLIF(customer_level, ''), CAST(level AS CHAR), '未分级') AS label, COUNT(*) AS amount
            FROM erp_customer GROUP BY label
            """)
    List<Map<String, Object>> levelCounts();

    @Select("""
            SELECT DATE_FORMAT(create_time, '%Y-%m') AS month, COUNT(*) AS count
            FROM erp_customer GROUP BY month ORDER BY month
            """)
    List<Map<String, Object>> monthlyGrowth();

    @Select("""
            SELECT CASE followup_type WHEN '1' THEN '电话' WHEN '2' THEN '邮件'
                          WHEN '3' THEN '拜访' ELSE '其他' END AS label, COUNT(*) AS amount
            FROM erp_customer_followup GROUP BY label
            """)
    List<Map<String, Object>> followupCounts();

    @Select("""
            SELECT f.*, c.customer_name FROM erp_customer_followup f
            JOIN erp_customer c ON c.customer_id = f.customer_id
            WHERE f.customer_id = #{id} ORDER BY followup_time DESC, followup_id DESC
            """)
    List<CustomerFollowupVO> followups(@Param("id") Long customerId);

    @Insert("""
            INSERT INTO erp_customer_followup (customer_id, followup_type, followup_content, followup_result,
                next_followup_time, remark, followup_person, create_by)
            VALUES (#{customerId}, #{followupType}, #{followupContent}, #{followupResult},
                #{nextFollowupTime}, #{remark}, #{followupPerson}, #{followupPerson})
            """)
    int insertFollowup(CustomerFollowupVO row);
}
