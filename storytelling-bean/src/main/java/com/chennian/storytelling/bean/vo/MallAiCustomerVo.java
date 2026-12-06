package com.chennian.storytelling.bean.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * AI客服响应VO
 * 
 * @author chennian
 * @date 2025-01-27
 */
@Data
@EqualsAndHashCode(callSuper = false)
@ToString
public class MallAiCustomerVo implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 会话ID
     */
    private Long sessionId;

    /**
     * 消息ID
     */
    private Long messageId;

    /**
     * AI回复内容
     */
    private String content;

    /**
     * 消息格式: 1-文本, 2-图片, 3-语音, 4-视频, 5-文件, 6-商品卡片, 7-订单卡片
     */
    private Integer contentType;

    /**
     * 附加数据(JSON格式)，如商品信息、订单信息等
     */
    private String extraData;

    /**
     * AI响应时间(毫秒)
     */
    private Long responseTime;

    /**
     * AI模型名称
     */
    private String aiModel;

    /**
     * 是否建议转人工: 0-否, 1-是
     */
    private Integer suggestHuman;

    /**
     * 建议转人工原因
     */
    private String suggestReason;

    /**
     * 相关商品列表
     */
    private List<ProductCardVo> relatedProducts;

    /**
     * 相关订单列表
     */
    private List<OrderCardVo> relatedOrders;

    /**
     * 快捷回复选项
     */
    private List<QuickReplyVo> quickReplies;

    /**
     * 消息发送时间
     */
    private LocalDateTime sendTime;

    /**
     * 商品卡片VO
     */
    @Data
    public static class ProductCardVo implements Serializable {
        private Long productId;
        private String productName;
        private String productImage;
        private String productPrice;
        private String productUrl;
    }

    /**
     * 订单卡片VO
     */
    @Data
    public static class OrderCardVo implements Serializable {
        private Long orderId;
        private String orderNo;
        private String orderStatus;
        private String orderAmount;
        private String orderUrl;
        private LocalDateTime createTime;
    }

    /**
     * 快捷回复VO
     */
    @Data
    public static class QuickReplyVo implements Serializable {
        private String text;
        private String value;
        private Integer type;
    }
}