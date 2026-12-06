package com.chennian.storytelling.service.mall.Impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chennian.storytelling.bean.dto.MallAiCustomerMessageDto;
import com.chennian.storytelling.bean.dto.MallAiCustomerServiceDto;
import com.chennian.storytelling.bean.model.mall.*;
import com.chennian.storytelling.bean.param.MallAiCustomerParam;
import com.chennian.storytelling.bean.vo.MallAiCustomerVo;
import com.chennian.storytelling.dao.MallAiCustomerServiceMapper;
import com.chennian.storytelling.dao.MallAiCustomerMessageMapper;
import com.chennian.storytelling.dao.MallAiKnowledgeBaseMapper;
import com.chennian.storytelling.dao.MallAiCustomerConfigMapper;
import com.chennian.storytelling.dao.MallProductMapper;
import com.chennian.storytelling.dao.MallOrderMapper;
import com.chennian.storytelling.dao.MallCartMapper;
import com.chennian.storytelling.dao.MallUserMapper;
import com.chennian.storytelling.service.ai.DeepSeekApiService;
import com.chennian.storytelling.service.mall.MallAiCustomerService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AI客服服务实现类
 * 
 * @author chennian
 * @date 2025-01-27
 */
@Slf4j
@Service
public class MallAiCustomerServiceImpl extends ServiceImpl<MallAiCustomerServiceMapper, MallAiCustomerSession> implements MallAiCustomerService {

    @Autowired
    private MallAiCustomerServiceMapper aiCustomerServiceMapper;

    @Autowired
    private MallAiCustomerMessageMapper aiCustomerMessageMapper;

    @Autowired
    private MallAiKnowledgeBaseMapper aiKnowledgeBaseMapper;

    @Autowired
    private MallAiCustomerConfigMapper aiCustomerConfigMapper;

    @Autowired
    private MallProductMapper mallProductMapper;

    @Autowired
    private MallOrderMapper mallOrderMapper;

    @Autowired
    private MallCartMapper mallCartMapper;

    @Autowired
    private MallUserMapper mallUserMapper;

    @Autowired
    private DeepSeekApiService deepSeekApiService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MallAiCustomerVo sendMessage(MallAiCustomerParam param) {
        log.info("AI客服接收消息: userId={}, content={}", param.getUserId(), param.getContent());
        
        Long sessionId = param.getSessionId();
        
        // 如果没有会话ID，创建新会话
        if (sessionId == null) {
            MallAiCustomerServiceDto session = createSession(param.getUserId(), param.getSessionType());
            sessionId = session.getId();
        }
        
        // 保存用户消息
        MallAiCustomerMessage userMessage = new MallAiCustomerMessage();
        userMessage.setSessionId(sessionId);
        userMessage.setUserId(param.getUserId());
        userMessage.setMessageType(1); // 用户消息
        userMessage.setContent(param.getContent());
        userMessage.setContentType(param.getContentType());
        userMessage.setExtraData(param.getExtraData());
        userMessage.setStatus(1); // 已发送
        userMessage.setSendTime(LocalDateTime.now());
        userMessage.setCreateTime(LocalDateTime.now());
        userMessage.setUpdateTime(LocalDateTime.now());
        aiCustomerMessageMapper.insert(userMessage);
        
        // AI智能回复
        long startTime = System.currentTimeMillis();
        String aiReply = intelligentMatch(param.getContent(), param.getUserId());
        long responseTime = System.currentTimeMillis() - startTime;
        
        // 保存AI回复消息
        MallAiCustomerMessage aiMessage = new MallAiCustomerMessage();
        aiMessage.setSessionId(sessionId);
        aiMessage.setUserId(param.getUserId());
        aiMessage.setMessageType(2); // AI回复
        aiMessage.setContent(aiReply);
        aiMessage.setContentType(1); // 文本
        aiMessage.setStatus(1); // 已发送
        aiMessage.setAiModel("GPT-3.5");
        aiMessage.setResponseTime(responseTime);
        aiMessage.setSendTime(LocalDateTime.now());
        aiMessage.setCreateTime(LocalDateTime.now());
        aiMessage.setUpdateTime(LocalDateTime.now());
        aiCustomerMessageMapper.insert(aiMessage);
        
        // 构建返回结果
        MallAiCustomerVo result = new MallAiCustomerVo();
        result.setSessionId(sessionId);
        result.setMessageId(aiMessage.getId());
        result.setContent(aiReply);
        result.setContentType(1);
        result.setResponseTime(responseTime);
        result.setAiModel("GPT-3.5");
        result.setSuggestHuman(0);
        result.setSendTime(LocalDateTime.now());
        
        // 获取快捷回复
        result.setQuickReplies(getQuickReplies(param.getSessionType()));
        
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MallAiCustomerServiceDto createSession(Long userId, Integer sessionType) {
        log.info("创建AI客服会话: userId={}, sessionType={}", userId, sessionType);
        
        // 获取用户信息
        MallUser user = mallUserMapper.selectById(userId);
        
        com.chennian.storytelling.bean.model.mall.MallAiCustomerSession session = new com.chennian.storytelling.bean.model.mall.MallAiCustomerSession();
        session.setUserId(userId);
        session.setSessionTitle("AI客服咨询");
        session.setStatus(0); // 进行中
        session.setSessionType(sessionType != null ? sessionType : 5); // 默认其他类型
        session.setStartTime(LocalDateTime.now());
        session.setCreateTime(LocalDateTime.now());
        session.setUpdateTime(LocalDateTime.now());
        
        aiCustomerServiceMapper.insert(session);
        
        // 转换为DTO
        MallAiCustomerServiceDto dto = new MallAiCustomerServiceDto();
        BeanUtils.copyProperties(session, dto);
        if (user != null) {
            dto.setUserNickname(user.getNickname());
            dto.setUserAvatar(user.getAvatarUrl());
        }
        
        return dto;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean endSession(Long sessionId, Long userId, Integer rating, String feedback) {
        log.info("结束AI客服会话: sessionId={}, userId={}", sessionId, userId);
        
        com.chennian.storytelling.bean.model.mall.MallAiCustomerSession session = aiCustomerServiceMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            return false;
        }
        
        session.setStatus(1); // 已结束
        session.setRating(rating);
        session.setFeedback(feedback);
        session.setEndTime(LocalDateTime.now());
        session.setUpdateTime(LocalDateTime.now());
        
        return aiCustomerServiceMapper.updateById(session) > 0;
    }

    @Override
    public IPage<MallAiCustomerServiceDto> getUserSessions(Long userId, Page<MallAiCustomerSession> page) {
        LambdaQueryWrapper<MallAiCustomerSession> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(MallAiCustomerSession::getUserId, userId)
                .orderByDesc(MallAiCustomerSession::getCreateTime);
        
        IPage<MallAiCustomerSession> sessionPage = aiCustomerServiceMapper.selectPage(page, wrapper);
        
        // 转换为DTO
        IPage<MallAiCustomerServiceDto> dtoPage = new Page<>();
        BeanUtils.copyProperties(sessionPage, dtoPage);
        
        List<MallAiCustomerServiceDto> dtoList = sessionPage.getRecords().stream().map(session -> {
            MallAiCustomerServiceDto dto = new MallAiCustomerServiceDto();
            BeanUtils.copyProperties(session, dto);
            
            // 获取最新消息
            LambdaQueryWrapper<MallAiCustomerMessage> messageWrapper = new LambdaQueryWrapper<>();
            messageWrapper.eq(MallAiCustomerMessage::getSessionId, session.getId())
                    .orderByDesc(MallAiCustomerMessage::getSendTime)
                    .last("LIMIT 1");
            MallAiCustomerMessage lastMessage = aiCustomerMessageMapper.selectOne(messageWrapper);
            if (lastMessage != null) {
                dto.setLastMessage(lastMessage.getContent());
                dto.setLastMessageTime(lastMessage.getSendTime());
            }
            
            return dto;
        }).collect(Collectors.toList());
        
        dtoPage.setRecords(dtoList);
        return dtoPage;
    }

    @Override
    public MallAiCustomerServiceDto getSessionDetail(Long sessionId, Long userId) {
        com.chennian.storytelling.bean.model.mall.MallAiCustomerSession session = aiCustomerServiceMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            return null;
        }
        
        MallAiCustomerServiceDto dto = new MallAiCustomerServiceDto();
        BeanUtils.copyProperties(session, dto);
        
        // 获取用户信息
        MallUser user = mallUserMapper.selectById(userId);
        if (user != null) {
            dto.setUserNickname(user.getNickname());
            dto.setUserAvatar(user.getAvatarUrl());
        }
        
        return dto;
    }

    @Override
    public IPage<MallAiCustomerMessageDto> getSessionMessages(Long sessionId, Long userId, Page<MallAiCustomerMessage> page) {
        // 验证会话权限
        com.chennian.storytelling.bean.model.mall.MallAiCustomerSession session = aiCustomerServiceMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            return new Page<>();
        }
        
        LambdaQueryWrapper<MallAiCustomerMessage> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(MallAiCustomerMessage::getSessionId, sessionId)
                .orderByAsc(MallAiCustomerMessage::getSendTime);
        
        IPage<MallAiCustomerMessage> messagePage = aiCustomerMessageMapper.selectPage(page, wrapper);
        
        // 转换为DTO
        IPage<MallAiCustomerMessageDto> dtoPage = new Page<>();
        BeanUtils.copyProperties(messagePage, dtoPage);
        
        List<MallAiCustomerMessageDto> dtoList = messagePage.getRecords().stream().map(message -> {
            MallAiCustomerMessageDto dto = new MallAiCustomerMessageDto();
            BeanUtils.copyProperties(message, dto);
            
            // 设置消息类型名称
            switch (message.getMessageType()) {
                case 1:
                    dto.setMessageTypeName("用户消息");
                    break;
                case 2:
                    dto.setMessageTypeName("AI回复");
                    break;
                case 3:
                    dto.setMessageTypeName("系统消息");
                    break;
            }
            
            return dto;
        }).collect(Collectors.toList());
        
        dtoPage.setRecords(dtoList);
        return dtoPage;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean transferToHuman(Long sessionId, Long userId, String reason) {
        log.info("转人工客服: sessionId={}, userId={}, reason={}", sessionId, userId, reason);
        
        com.chennian.storytelling.bean.model.mall.MallAiCustomerSession session = aiCustomerServiceMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            return false;
        }
        
        session.setStatus(2); // 转人工
        session.setRemark(reason);
        session.setUpdateTime(LocalDateTime.now());
        
        // 添加系统消息
        MallAiCustomerMessage systemMessage = new MallAiCustomerMessage();
        systemMessage.setSessionId(sessionId);
        systemMessage.setUserId(userId);
        systemMessage.setMessageType(3); // 系统消息
        systemMessage.setContent("您的咨询已转接人工客服，请稍候...");
        systemMessage.setContentType(1);
        systemMessage.setStatus(1);
        systemMessage.setSendTime(LocalDateTime.now());
        systemMessage.setCreateTime(LocalDateTime.now());
        systemMessage.setUpdateTime(LocalDateTime.now());
        aiCustomerMessageMapper.insert(systemMessage);
        
        return aiCustomerServiceMapper.updateById(session) > 0;
    }

    @Override
    public String intelligentMatch(String question, Long userId) {
        log.info("AI智能匹配: question={}, userId={}", question, userId);
        
        if (!StringUtils.hasText(question)) {
            return "请输入您的问题，我会尽力为您解答。";
        }
        
        // 使用DeepSeek API进行智能对话
        return deepSeekApiService.chat(question, userId);
    }

    @Override
    public MallAiCustomerVo.ProductCardVo getProductInfo(Long productId) {
        MallProduct product = mallProductMapper.selectById(productId);
        if (product == null) {
            return null;
        }
        
        MallAiCustomerVo.ProductCardVo cardVo = new MallAiCustomerVo.ProductCardVo();
        cardVo.setProductId(product.getId());
        cardVo.setProductName(product.getProductName());
        cardVo.setProductImage(product.getMainImage());
        cardVo.setProductPrice(product.getSalePrice().toString());
        cardVo.setProductUrl("/product/detail/" + product.getId());
        
        return cardVo;
    }

    @Override
    public MallAiCustomerVo.OrderCardVo getOrderInfo(Long orderId, Long userId) {
        MallOrder order = mallOrderMapper.selectById(orderId);
        if (order == null || !order.getUserId().equals(userId)) {
            return null;
        }
        
        MallAiCustomerVo.OrderCardVo cardVo = new MallAiCustomerVo.OrderCardVo();
        cardVo.setOrderId(order.getId());
        cardVo.setOrderNo(order.getOrderSn());
        cardVo.setOrderStatus(getOrderStatusName(order.getStatus()));
        cardVo.setOrderAmount(order.getTotalAmount().toString());
        cardVo.setOrderUrl("/order/detail/" + order.getId());
        cardVo.setCreateTime(order.getCreateTime());
        
        return cardVo;
    }

    @Override
    public Integer getCartCount(Long userId) {
        LambdaQueryWrapper<MallCart> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(MallCart::getUserId, userId)
                .eq(MallCart::getIsSelected, 1);
        return Math.toIntExact(mallCartMapper.selectCount(wrapper));
    }

    @Override
    public String getOrderStatistics(Long userId) {
        LambdaQueryWrapper<MallOrder> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(MallOrder::getUserId, userId);
        
        Long totalOrders = mallOrderMapper.selectCount(wrapper);
        
        wrapper.eq(MallOrder::getStatus, 1); // 待付款
        Long pendingPayment = mallOrderMapper.selectCount(wrapper);
        
        wrapper.clear();
        wrapper.eq(MallOrder::getUserId, userId)
                .eq(MallOrder::getStatus, 2); // 待发货
        Long pendingShipment = mallOrderMapper.selectCount(wrapper);
        
        return String.format("您共有%d个订单，其中%d个待付款，%d个待发货", totalOrders, pendingPayment, pendingShipment);
    }

    @Override
    public List<MallAiCustomerVo.QuickReplyVo> getQuickReplies(Integer sessionType) {
        List<MallAiCustomerVo.QuickReplyVo> quickReplies = new ArrayList<>();
        
        // 根据会话类型返回不同的快捷回复
        switch (sessionType == null ? 5 : sessionType) {
            case 1: // 商品咨询
                quickReplies.add(createQuickReply("查看商品详情", "product_detail", 1));
                quickReplies.add(createQuickReply("商品规格说明", "product_spec", 1));
                quickReplies.add(createQuickReply("价格优惠信息", "price_info", 1));
                break;
            case 2: // 订单查询
                quickReplies.add(createQuickReply("查询订单状态", "order_status", 1));
                quickReplies.add(createQuickReply("物流跟踪", "logistics_track", 1));
                quickReplies.add(createQuickReply("修改收货地址", "change_address", 1));
                break;
            case 3: // 售后服务
                quickReplies.add(createQuickReply("申请退货", "return_goods", 1));
                quickReplies.add(createQuickReply("申请换货", "exchange_goods", 1));
                quickReplies.add(createQuickReply("质量问题反馈", "quality_feedback", 1));
                break;
            default:
                quickReplies.add(createQuickReply("转人工客服", "transfer_human", 2));
                quickReplies.add(createQuickReply("常见问题", "faq", 1));
                quickReplies.add(createQuickReply("联系方式", "contact_info", 1));
                break;
        }
        
        return quickReplies;
    }

    @Override
    public void recordUserAction(Long userId, String action, String data) {
        log.info("记录用户行为: userId={}, action={}, data={}", userId, action, data);
        // 这里可以记录用户行为日志，用于后续分析和优化
    }

    @Override
    public String getAiConfig(String configKey) {
        LambdaQueryWrapper<MallAiCustomerConfig> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(MallAiCustomerConfig::getConfigKey, configKey)
                .eq(MallAiCustomerConfig::getStatus, 1);
        
        MallAiCustomerConfig config = aiCustomerConfigMapper.selectOne(wrapper);
        return config != null ? config.getConfigValue() : null;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateKnowledgeStats(Long knowledgeId, Boolean isAccurate) {
        MallAiKnowledgeBase knowledge = aiKnowledgeBaseMapper.selectById(knowledgeId);
        if (knowledge != null) {
            knowledge.setUseCount(knowledge.getUseCount() + 1);
            if (isAccurate) {
                // 更新准确率逻辑
                double currentAccuracy = knowledge.getAccuracy() != null ? knowledge.getAccuracy() : 0.0;
                double newAccuracy = (currentAccuracy * (knowledge.getUseCount() - 1) + 1.0) / knowledge.getUseCount();
                knowledge.setAccuracy(newAccuracy);
            }
            knowledge.setUpdateTime(LocalDateTime.now());
            aiKnowledgeBaseMapper.updateById(knowledge);
        }
    }

    @Override
    public Map<String, Object> getSessionStatistics(String startDate, String endDate) {
        LocalDateTime start = StringUtils.hasText(startDate) ? LocalDate.parse(startDate).atStartOfDay() : null;
        LocalDateTime end = StringUtils.hasText(endDate) ? LocalDate.parse(endDate).plusDays(1).atStartOfDay() : null;
        if (start != null && end != null && !start.isBefore(end)) {
            throw new IllegalArgumentException("Start date must not be after end date");
        }
        return aiCustomerServiceMapper.getSessionStatistics(start, end);
    }

    @Override
    public List<Map<String, Object>> getPopularQuestions(Integer limit) {
        return knowledgeResults(aiKnowledgeBaseMapper.selectList(new LambdaQueryWrapper<MallAiKnowledgeBase>()
                .eq(MallAiKnowledgeBase::getStatus, 1)
                .orderByDesc(MallAiKnowledgeBase::getUseCount)
                .orderByAsc(MallAiKnowledgeBase::getPriority)
                .last("LIMIT " + boundedLimit(limit))));
    }

    @Override
    public List<Map<String, Object>> searchKnowledge(String keywords, String category, Integer limit) {
        if (!StringUtils.hasText(keywords)) {
            throw new IllegalArgumentException("Search keywords are required");
        }
        LambdaQueryWrapper<MallAiKnowledgeBase> query = new LambdaQueryWrapper<MallAiKnowledgeBase>()
                .eq(MallAiKnowledgeBase::getStatus, 1)
                .and(q -> q.like(MallAiKnowledgeBase::getQuestion, keywords)
                        .or().like(MallAiKnowledgeBase::getKeywords, keywords));
        if (StringUtils.hasText(category)) {
            query.eq(MallAiKnowledgeBase::getCategory, Integer.valueOf(category));
        }
        return knowledgeResults(aiKnowledgeBaseMapper.selectList(query
                .orderByAsc(MallAiKnowledgeBase::getPriority)
                .orderByDesc(MallAiKnowledgeBase::getUseCount)
                .last("LIMIT " + boundedLimit(limit))));
    }

    private int boundedLimit(Integer limit) {
        return limit == null ? 10 : Math.max(1, Math.min(limit, 100));
    }

    private List<Map<String, Object>> knowledgeResults(List<MallAiKnowledgeBase> knowledge) {
        return knowledge.stream().map(item -> {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", item.getId());
            result.put("category", item.getCategory());
            result.put("question", item.getQuestion());
            result.put("answer", item.getAnswer());
            result.put("useCount", item.getUseCount());
            return result;
        }).collect(Collectors.toList());
    }

    /**
     * 创建快捷回复
     */
    private MallAiCustomerVo.QuickReplyVo createQuickReply(String text, String value, Integer type) {
        MallAiCustomerVo.QuickReplyVo quickReply = new MallAiCustomerVo.QuickReplyVo();
        quickReply.setText(text);
        quickReply.setValue(value);
        quickReply.setType(type);
        return quickReply;
    }

    /**
     * 获取订单状态名称
     */
    private String getOrderStatusName(Integer status) {
        switch (status) {
            case 0: return "待确认";
            case 1: return "待付款";
            case 2: return "待发货";
            case 3: return "已发货";
            case 4: return "已完成";
            case 5: return "已取消";
            default: return "未知状态";
        }
    }
}
