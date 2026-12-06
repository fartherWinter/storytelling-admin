package com.chennian.storytelling.service.mall;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chennian.storytelling.bean.dto.MallAiCustomerMessageDto;
import com.chennian.storytelling.bean.dto.MallAiCustomerServiceDto;
import com.chennian.storytelling.bean.model.mall.MallAiCustomerMessage;
import com.chennian.storytelling.bean.model.mall.MallAiCustomerSession;
import com.chennian.storytelling.bean.param.MallAiCustomerParam;
import com.chennian.storytelling.bean.vo.MallAiCustomerVo;

import java.util.List;
import java.util.Map;

/**
 * AI客服服务接口
 * 
 * @author chennian
 * @date 2025-01-27
 */
public interface MallAiCustomerService {

    /**
     * 发送消息给AI客服
     * 
     * @param param 客服请求参数
     * @return AI回复
     */
    MallAiCustomerVo sendMessage(MallAiCustomerParam param);

    /**
     * 创建新的客服会话
     * 
     * @param userId 用户ID
     * @param sessionType 会话类型
     * @return 会话信息
     */
    MallAiCustomerServiceDto createSession(Long userId, Integer sessionType);

    /**
     * 结束客服会话
     * 
     * @param sessionId 会话ID
     * @param userId 用户ID
     * @param rating 评分
     * @param feedback 反馈
     * @return 是否成功
     */
    Boolean endSession(Long sessionId, Long userId, Integer rating, String feedback);

    /**
     * 获取用户的客服会话列表
     * 
     * @param userId 用户ID
     * @param page 分页参数
     * @return 会话列表
     */
    IPage<MallAiCustomerServiceDto> getUserSessions(Long userId, Page<MallAiCustomerSession> page);

    /**
     * 获取会话详情
     * 
     * @param sessionId 会话ID
     * @param userId 用户ID
     * @return 会话详情
     */
    MallAiCustomerServiceDto getSessionDetail(Long sessionId, Long userId);

    /**
     * 获取会话消息列表
     * 
     * @param sessionId 会话ID
     * @param userId 用户ID
     * @param page 分页参数
     * @return 消息列表
     */
    IPage<MallAiCustomerMessageDto> getSessionMessages(Long sessionId, Long userId, Page<MallAiCustomerMessage> page);

    /**
     * 转人工客服
     * 
     * @param sessionId 会话ID
     * @param userId 用户ID
     * @param reason 转人工原因
     * @return 是否成功
     */
    Boolean transferToHuman(Long sessionId, Long userId, String reason);

    /**
     * 智能问答匹配
     * 
     * @param question 用户问题
     * @param userId 用户ID
     * @return 匹配的答案
     */
    String intelligentMatch(String question, Long userId);

    /**
     * 获取商品相关信息
     * 
     * @param productId 商品ID
     * @return 商品信息
     */
    MallAiCustomerVo.ProductCardVo getProductInfo(Long productId);

    /**
     * 获取订单相关信息
     * 
     * @param orderId 订单ID
     * @param userId 用户ID
     * @return 订单信息
     */
    MallAiCustomerVo.OrderCardVo getOrderInfo(Long orderId, Long userId);

    /**
     * 获取用户购物车信息
     * 
     * @param userId 用户ID
     * @return 购物车商品数量
     */
    Integer getCartCount(Long userId);

    /**
     * 获取用户订单统计
     * 
     * @param userId 用户ID
     * @return 订单统计信息
     */
    String getOrderStatistics(Long userId);

    /**
     * 获取快捷回复选项
     * 
     * @param sessionType 会话类型
     * @return 快捷回复列表
     */
    List<MallAiCustomerVo.QuickReplyVo> getQuickReplies(Integer sessionType);

    /**
     * 记录用户行为
     * 
     * @param userId 用户ID
     * @param action 行为类型
     * @param data 行为数据
     */
    void recordUserAction(Long userId, String action, String data);

    /**
     * 获取AI客服配置
     * 
     * @param configKey 配置键
     * @return 配置值
     */
    String getAiConfig(String configKey);

    /**
     * 更新知识库使用统计
     * 
     * @param knowledgeId 知识库ID
     * @param isAccurate 是否准确匹配
     */
    void updateKnowledgeStats(Long knowledgeId, Boolean isAccurate);

    Map<String, Object> getSessionStatistics(String startDate, String endDate);

    List<Map<String, Object>> getPopularQuestions(Integer limit);

    List<Map<String, Object>> searchKnowledge(String keywords, String category, Integer limit);
}
