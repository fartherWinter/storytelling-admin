package com.chennian.storytelling.bean.model.mall;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI客服消息实体类
 * 
 * @author chennian
 * @date 2025-01-27
 */
@Data
@EqualsAndHashCode(callSuper = false)
@ToString
@TableName("mall_ai_customer_message")
public class MallAiCustomerMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 消息ID
     */
    @TableId(value = "id", type = IdType.ASSIGN_ID)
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
     * 消息内容
     */
    private String content;

    /**
     * 消息格式: 1-文本, 2-图片, 3-语音, 4-视频, 5-文件, 6-商品卡片, 7-订单卡片
     */
    private Integer contentType;

    /**
     * 附加数据(JSON格式)，如商品ID、订单ID等
     */
    private String extraData;

    /**
     * 消息状态: 0-发送中, 1-已发送, 2-发送失败, 3-已读
     */
    private Integer status;

    /**
     * AI模型名称
     */
    private String aiModel;

    /**
     * AI响应时间(毫秒)
     */
    private Long responseTime;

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