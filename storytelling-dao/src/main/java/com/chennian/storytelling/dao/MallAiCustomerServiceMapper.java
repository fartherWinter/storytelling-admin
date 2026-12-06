package com.chennian.storytelling.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chennian.storytelling.bean.model.mall.MallAiCustomerSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * AI客服会话Mapper接口
 *
 * @author chennian
 * @date 2024-01-01
 */
@Mapper
public interface MallAiCustomerServiceMapper extends BaseMapper<MallAiCustomerSession> {

    /**
     * 根据用户ID获取进行中的会话
     *
     * @param userId 用户ID
     * @return 会话信息
     */
    @Select("SELECT * FROM mall_ai_customer_session WHERE user_id = #{userId} AND status = 0 ORDER BY create_time DESC LIMIT 1")
    MallAiCustomerSession getActiveSessionByUserId(@Param("userId") Long userId);

    /**
     * 根据用户ID获取会话列表
     *
     * @param userId 用户ID
     * @param limit 限制数量
     * @return 会话列表
     */
    @Select("SELECT * FROM mall_ai_customer_session WHERE user_id = #{userId} ORDER BY create_time DESC LIMIT #{limit}")
    List<MallAiCustomerSession> getSessionsByUserId(@Param("userId") Long userId, @Param("limit") Integer limit);

    /**
     * 更新会话结束时间
     *
     * @param sessionId 会话ID
     * @param endTime 结束时间
     * @return 更新行数
     */
    @Update("UPDATE mall_ai_customer_session SET end_time = #{endTime}, status = 1, update_time = NOW() WHERE id = #{sessionId}")
    int updateSessionEndTime(@Param("sessionId") String sessionId, @Param("endTime") LocalDateTime endTime);

    /**
     * 更新会话状态为转人工
     *
     * @param sessionId 会话ID
     * @return 更新行数
     */
    @Update("UPDATE mall_ai_customer_session SET status = 2, update_time = NOW() WHERE id = #{sessionId}")
    int transferToHuman(@Param("sessionId") String sessionId);

    /**
     * 更新会话评分和反馈
     *
     * @param sessionId 会话ID
     * @param rating 评分
     * @param feedback 反馈
     * @return 更新行数
     */
    @Update("UPDATE mall_ai_customer_session SET rating = #{rating}, feedback = #{feedback}, update_time = NOW() WHERE id = #{sessionId}")
    int updateSessionRating(@Param("sessionId") String sessionId, @Param("rating") Integer rating, @Param("feedback") String feedback);

    /**
     * 获取会话统计信息
     *
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @return 统计结果
     */
    @Select({"<script>",
            "SELECT COUNT(*) AS total, COALESCE(SUM(status = 0), 0) AS active,",
            "COALESCE(SUM(status = 1), 0) AS ended, COALESCE(SUM(status = 2), 0) AS transferred,",
            "AVG(rating) AS averageRating FROM mall_ai_customer_session WHERE 1 = 1",
            "<if test='startTime != null'>AND create_time &gt;= #{startTime}</if>",
            "<if test='endTime != null'>AND create_time &lt; #{endTime}</if>",
            "</script>"})
    Map<String, Object> getSessionStatistics(@Param("startTime") LocalDateTime startTime,
                                             @Param("endTime") LocalDateTime endTime);
}
