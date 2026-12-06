package com.chennian.storytelling.bean.param;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.Serializable;

/**
 * AI客服请求参数
 * 
 * @author chennian
 * @date 2025-01-27
 */
@Data
@EqualsAndHashCode(callSuper = false)
@ToString
public class MallAiCustomerParam implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 会话ID（可选，新会话时为空）
     */
    private Long sessionId;

    /**
     * 用户ID
     */
    @NotNull(message = "用户ID不能为空")
    private Long userId;

    /**
     * 消息内容
     */
    @NotBlank(message = "消息内容不能为空")
    private String content;

    /**
     * 消息格式: 1-文本, 2-图片, 3-语音, 4-视频, 5-文件
     */
    private Integer contentType = 1;

    /**
     * 会话类型: 1-商品咨询, 2-订单查询, 3-售后服务, 4-投诉建议, 5-其他
     */
    private Integer sessionType = 5;

    /**
     * 附加数据(JSON格式)，如商品ID、订单ID等
     */
    private String extraData;

    /**
     * 是否需要转人工: 0-否, 1-是
     */
    private Integer needHuman = 0;

    /**
     * 客户端类型: 1-Web, 2-小程序, 3-APP
     */
    private Integer clientType = 1;

    /**
     * 设备信息
     */
    private String deviceInfo;
}