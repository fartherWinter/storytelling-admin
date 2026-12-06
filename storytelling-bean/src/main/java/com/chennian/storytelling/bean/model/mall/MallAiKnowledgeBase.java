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
 * AI客服知识库实体类
 * 
 * @author chennian
 * @date 2025-01-27
 */
@Data
@EqualsAndHashCode(callSuper = false)
@ToString
@TableName("mall_ai_knowledge_base")
public class MallAiKnowledgeBase implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 知识库ID
     */
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 问题分类: 1-商品相关, 2-订单相关, 3-支付相关, 4-物流相关, 5-售后相关, 6-账户相关, 7-其他
     */
    private Integer category;

    /**
     * 问题标题
     */
    private String question;

    /**
     * 问题关键词(用于匹配)，多个关键词用逗号分隔
     */
    private String keywords;

    /**
     * 标准答案
     */
    private String answer;

    /**
     * 扩展答案(JSON格式)，可包含图片、链接等
     */
    private String extendedAnswer;

    /**
     * 问题优先级: 1-高, 2-中, 3-低
     */
    private Integer priority;

    /**
     * 使用次数
     */
    private Integer useCount;

    /**
     * 匹配准确率
     */
    private Double accuracy;

    /**
     * 状态: 0-禁用, 1-启用
     */
    private Integer status;

    /**
     * 创建人
     */
    private String createBy;

    /**
     * 更新人
     */
    private String updateBy;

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