package com.chennian.storytelling.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chennian.storytelling.bean.model.mall.MallAiCustomerMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI客服消息Mapper接口
 *
 * @author chennian
 * @date 2024-01-01
 */
@Mapper
public interface MallAiCustomerMessageMapper extends BaseMapper<MallAiCustomerMessage> {

    /**
     * 根据会话ID获取消息列表
     *
     * @param sessionId 会话ID
     * @param limit 限制数量
     * @return 消息列表
     */
    @Select("SELECT * FROM mall_ai_customer_message WHERE session_id = #{sessionId} ORDER BY send_time ASC LIMIT #{limit}")
    List<MallAiCustomerMessage> getMessagesBySessionId(@Param("sessionId") String sessionId, @Param("limit") Integer limit);

    /**
     * 获取会话的最新消息
     *
     * @param sessionId 会话ID
     * @return 最新消息
     */
    @Select("SELECT * FROM mall_ai_customer_message WHERE session_id = #{sessionId} ORDER BY send_time DESC LIMIT 1")
    MallAiCustomerMessage getLatestMessageBySessionId(@Param("sessionId") String sessionId);

    /**
     * 获取会话消息数量
     *
     * @param sessionId 会话ID
     * @return 消息数量
     */
    @Select("SELECT COUNT(*) FROM mall_ai_customer_message WHERE session_id = #{sessionId}")
    Integer getMessageCountBySessionId(@Param("sessionId") String sessionId);

    /**
     * 根据用户ID获取最近的消息
     *
     * @param userId 用户ID
     * @param limit 限制数量
     * @return 消息列表
     */
    @Select("SELECT * FROM mall_ai_customer_message WHERE user_id = #{userId} ORDER BY send_time DESC LIMIT #{limit}")
    List<MallAiCustomerMessage> getRecentMessagesByUserId(@Param("userId") Long userId, @Param("limit") Integer limit);

    /**
     * 更新消息状态
     *
     * @param messageId 消息ID
     * @param status 状态
     * @return 更新行数
     */
    @Update("UPDATE mall_ai_customer_message SET message_status = #{status}, update_time = NOW() WHERE message_id = #{messageId}")
    int updateMessageStatus(@Param("messageId") String messageId, @Param("status") String status);

    /**
     * 获取AI响应时间统计
     *
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @return 统计结果
     */
    @Select("SELECT ai_model_name, AVG(ai_response_time) as avg_response_time, COUNT(*) as message_count FROM mall_ai_customer_message WHERE message_type = 'AI_REPLY' AND send_time BETWEEN #{startTime} AND #{endTime} GROUP BY ai_model_name")
    List<Object> getAiResponseTimeStatistics(@Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);

    /**
     * 获取消息类型统计
     *
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @return 统计结果
     */
    @Select("SELECT message_type, COUNT(*) as count FROM mall_ai_customer_message WHERE send_time BETWEEN #{startTime} AND #{endTime} GROUP BY message_type")
    List<Object> getMessageTypeStatistics(@Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);

    /**
     * 删除指定时间之前的消息（数据清理）
     *
     * @param beforeTime 时间点
     * @return 删除行数
     */
    @Update("DELETE FROM mall_ai_customer_message WHERE send_time < #{beforeTime}")
    int deleteMessagesBefore(@Param("beforeTime") LocalDateTime beforeTime);
}