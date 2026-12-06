package com.chennian.storytelling.bean.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI客服消息DTO
 * 
 * @author chennian
 * @date 2025-01-27
 */
@Data
@EqualsAndHashCode(callSuper = false)
@ToString
public class MallAiCustomerMessageDto implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 消息ID
     */
    private Long id;

    /**
     * 会话ID
     */
    private Long sessionId;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 消息类型: 1-用户消息, 2-AI回复, 3-系统消息
     */
    private Integer messageType;

    /**
     * 消息类型名称
     */
    private String messageTypeName;

    /**
     * 消息内容
     */
    private String content;

    /**
     * 消息格式: 1-文本, 2-图片, 3-语音, 4-视频, 5-文件, 6-商品卡片, 7-订单卡片
     */
    private Integer contentType;

    /**
     * 消息格式名称
     */
    private String contentTypeName;

    /**
     * 附加数据(JSON格式)，如商品ID、订单ID等
     */
    private String extraData;

    /**
     * 消息状态: 0-发送中, 1-已发送, 2-发送失败, 3-已读
     */
    private Integer status;

    /**
     * 消息状态名称
     */
    private String statusName;

    /**
     * AI模型名称
     */
    private String aiModel;

    /**
     * AI响应时间(毫秒)
     */
    private Long responseTime;

    /**
     * 发送者昵称
     */
    private String senderName;

    /**
     * 发送者头像
     */
    private String senderAvatar;

    /**
     * 消息发送时间
     */
    private LocalDateTime sendTime;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}