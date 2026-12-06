package com.chennian.storytelling.api.controller.mall;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chennian.storytelling.bean.dto.MallAiCustomerServiceDto;
import com.chennian.storytelling.bean.dto.MallAiCustomerMessageDto;
import com.chennian.storytelling.bean.param.MallAiCustomerParam;
import com.chennian.storytelling.bean.vo.MallAiCustomerVo;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.common.utils.PageParam;
import com.chennian.storytelling.service.mall.MallAiCustomerService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import jakarta.validation.Valid;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

/**
 * AI客服控制器
 * 提供AI客服相关的API接口
 *
 * @author chennian
 * @date 2024-01-01
 */
@Api(tags = "AI客服管理")
@RestController
@RequestMapping("/mall/ai-customer")
@Validated
public class MallAiCustomerController {

    @Autowired
    private MallAiCustomerService aiCustomerService;

    /**
     * 发送消息给AI客服
     */
    @ApiOperation("发送消息给AI客服")
    @PostMapping("/send-message")
    public ServerResponseEntity<MallAiCustomerVo> sendMessage(
            @ApiParam("消息参数") @Valid @RequestBody MallAiCustomerParam param) {
        try {
            MallAiCustomerVo response = aiCustomerService.sendMessage(param);
            return ServerResponseEntity.success(response);
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("发送消息失败: " + e.getMessage());
        }
    }

    /**
     * 创建新的客服会话
     */
    @ApiOperation("创建新的客服会话")
    @PostMapping("/session")
    public ServerResponseEntity<MallAiCustomerServiceDto> createSession(
            @ApiParam("用户ID") @RequestParam Long userId,
            @ApiParam("会话类型") @RequestParam(required = false) Integer sessionType) {
        try {
            MallAiCustomerServiceDto session = aiCustomerService.createSession(userId, sessionType);
            return ServerResponseEntity.success(session);
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("创建会话失败: " + e.getMessage());
        }
    }

    /**
     * 结束客服会话
     */
    @ApiOperation("结束客服会话")
    @PutMapping("/session/{sessionId}/end")
    public ServerResponseEntity<String> endSession(
            @ApiParam("会话ID") @PathVariable Long sessionId,
            @RequestParam Long userId,
            @ApiParam("用户反馈") @RequestParam(required = false) String feedback,
            @ApiParam("服务评分") @RequestParam(required = false) Integer rating) {
        try {
            if (!aiCustomerService.endSession(sessionId, userId, rating, feedback)) {
                return ServerResponseEntity.showFailMsg("会话未结束");
            }
            return ServerResponseEntity.success("会话已结束");
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("结束会话失败: " + e.getMessage());
        }
    }

    /**
     * 获取用户的会话列表
     */
    @ApiOperation("获取用户的会话列表")
    @GetMapping("/sessions/user/{userId}")
    public ServerResponseEntity<List<MallAiCustomerServiceDto>> getUserSessions(
            @ApiParam("用户ID") @PathVariable Long userId,
            @ApiParam("限制数量") @RequestParam(defaultValue = "10") Integer limit) {
        try {
            List<MallAiCustomerServiceDto> sessions = aiCustomerService.getUserSessions(userId,
                    new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, Math.max(1, Math.min(limit, 100)))).getRecords();
            return ServerResponseEntity.success(sessions);
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("获取会话列表失败: " + e.getMessage());
        }
    }

    /**
     * 获取会话的消息列表
     */
    @ApiOperation("获取会话的消息列表")
    @GetMapping("/messages/{sessionId}")
    public ServerResponseEntity<List<MallAiCustomerMessageDto>> getSessionMessages(
            @ApiParam("会话ID") @PathVariable Long sessionId,
            @RequestParam Long userId,
            @ApiParam("限制数量") @RequestParam(defaultValue = "50") Integer limit) {
        try {
            List<MallAiCustomerMessageDto> messages = aiCustomerService.getSessionMessages(sessionId, userId,
                    new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, Math.max(1, Math.min(limit, 100)))).getRecords();
            return ServerResponseEntity.success(messages);
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("获取消息列表失败: " + e.getMessage());
        }
    }

    /**
     * 转人工客服
     */
    @ApiOperation("转人工客服")
    @PutMapping("/session/{sessionId}/transfer")
    public ServerResponseEntity<String> transferToHuman(
            @ApiParam("会话ID") @PathVariable Long sessionId,
            @RequestParam Long userId,
            @ApiParam("转人工原因") @RequestParam(required = false) String reason) {
        try {
            if (!aiCustomerService.transferToHuman(sessionId, userId, reason)) {
                return ServerResponseEntity.showFailMsg("会话未转人工");
            }
            return ServerResponseEntity.success("已转人工客服");
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("转人工失败: " + e.getMessage());
        }
    }

    /**
     * 智能问答（基于知识库）
     */
    @ApiOperation("智能问答")
    @PostMapping("/qa")
    public ServerResponseEntity<String> intelligentQA(
            @ApiParam("问题") @RequestParam String question,
            @RequestParam Long userId) {
        try {
            String response = aiCustomerService.intelligentMatch(question, userId);
            return ServerResponseEntity.success(response);
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("智能问答失败: " + e.getMessage());
        }
    }

    /**
     * 获取快捷回复选项
     */
    @ApiOperation("获取快捷回复选项")
    @GetMapping("/quick-replies")
    public ServerResponseEntity<List<MallAiCustomerVo.QuickReplyVo>> getQuickReplies(
            @ApiParam("会话类型") @RequestParam(required = false) Integer sessionType) {
        try {
            List<MallAiCustomerVo.QuickReplyVo> quickReplies = aiCustomerService.getQuickReplies(sessionType);
            return ServerResponseEntity.success(quickReplies);
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("获取快捷回复失败: " + e.getMessage());
        }
    }

    /**
     * 记录用户行为
     */
    @ApiOperation("记录用户行为")
    @PostMapping("/behavior")
    public ServerResponseEntity<String> recordUserBehavior(
            @ApiParam("用户ID") @RequestParam Long userId,
            @ApiParam("行为类型") @RequestParam String behaviorType,
            @ApiParam("行为数据") @RequestBody(required = false) Map<String, Object> behaviorData) {
        try {
            aiCustomerService.recordUserAction(userId, behaviorType, com.alibaba.fastjson.JSON.toJSONString(behaviorData));
            return ServerResponseEntity.success("行为记录成功");
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("记录行为失败: " + e.getMessage());
        }
    }

    /**
     * 获取AI配置信息
     */
    @ApiOperation("获取AI配置信息")
    @GetMapping("/config")
    public ServerResponseEntity<String> getAiConfig(
            @ApiParam("配置组") @RequestParam(required = false) String configGroup) {
        try {
            String config = aiCustomerService.getAiConfig(configGroup);
            return ServerResponseEntity.success(config);
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("获取配置失败: " + e.getMessage());
        }
    }

    /**
     * 获取会话统计信息
     */
    @ApiOperation("获取会话统计信息")
    @GetMapping("/statistics/sessions")
    public ServerResponseEntity<Map<String, Object>> getSessionStatistics(
            @ApiParam("开始日期") @RequestParam(required = false) String startDate,
            @ApiParam("结束日期") @RequestParam(required = false) String endDate) {
        try {
            Map<String, Object> statistics = aiCustomerService.getSessionStatistics(startDate, endDate);
            return ServerResponseEntity.success(statistics);
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("获取统计信息失败: " + e.getMessage());
        }
    }

    /**
     * 获取知识库热门问题
     */
    @ApiOperation("获取知识库热门问题")
    @GetMapping("/knowledge/popular")
    public ServerResponseEntity<List<Map<String, Object>>> getPopularQuestions(
            @ApiParam("限制数量") @RequestParam(defaultValue = "10") Integer limit) {
        try {
            List<Map<String, Object>> questions = aiCustomerService.getPopularQuestions(limit);
            return ServerResponseEntity.success(questions);
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("获取热门问题失败: " + e.getMessage());
        }
    }

    /**
     * 搜索知识库
     */
    @ApiOperation("搜索知识库")
    @GetMapping("/knowledge/search")
    public ServerResponseEntity<List<Map<String, Object>>> searchKnowledge(
            @ApiParam("搜索关键词") @RequestParam String keywords,
            @ApiParam("分类") @RequestParam(required = false) String category,
            @ApiParam("限制数量") @RequestParam(defaultValue = "10") Integer limit) {
        try {
            List<Map<String, Object>> results = aiCustomerService.searchKnowledge(keywords, category, limit);
            return ServerResponseEntity.success(results);
        } catch (Exception e) {
            return ServerResponseEntity.showFailMsg("搜索知识库失败: " + e.getMessage());
        }
    }
}
