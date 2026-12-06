package com.chennian.storytelling.bean.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * AI客服会话DTO
 * 
 * @author chennian
 * @date 2025-01-27
 */
@Data
@EqualsAndHashCode(callSuper = false)
@ToString
public class MallAiCustomerServiceDto implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 会话ID
     */
    private Long id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 用户昵称
     */
    private String userNickname;

    /**
     * 用户头像
     */
    private String userAvatar;

    /**
     * 会话标题
     */
    private String sessionTitle;

    /**
     * 会话状态: 0-进行中, 1-已结束, 2-转人工
     */
    private Integer status;

    /**
     * 会话状态名称
     */
    private String statusName;

    /**
     * 会话类型: 1-商品咨询, 2-订单查询, 3-售后服务, 4-投诉建议, 5-其他
     */
    private Integer sessionType;

    /**
     * 会话类型名称
     */
    private String sessionTypeName;

    /**
     * 客服评分: 1-5分
     */
    private Integer rating;

    /**
     * 用户反馈
     */
    private String feedback;

    /**
     * 会话开始时间
     */
    private LocalDateTime startTime;

    /**
     * 会话结束时间
     */
    private LocalDateTime endTime;

    /**
     * 会话时长(分钟)
     */
    private Long duration;

    /**
     * 消息数量
     */
    private Integer messageCount;

    /**
     * 最新消息内容
     */
    private String lastMessage;

    /**
     * 最新消息时间
     */
    private LocalDateTime lastMessageTime;

    /**
     * 消息列表
     */
    private List<MallAiCustomerMessageDto> messages;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 备注
     */
    private String remark;
}