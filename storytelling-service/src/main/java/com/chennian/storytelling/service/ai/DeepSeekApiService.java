package com.chennian.storytelling.service.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * DeepSeek API服务类
 * 用于调用DeepSeek AI模型进行智能对话
 *
 * @author chennian
 * @date 2025-01-27
 */
@Slf4j
@Service
public class DeepSeekApiService {

    @Value("${deepseek.api.key:}")
    private String apiKey;

    @Value("${deepseek.api.url:https://api.deepseek.com/v1/chat/completions}")
    private String apiUrl;

    @Value("${deepseek.api.model:deepseek-chat}")
    private String model;

    @Value("${deepseek.api.temperature:0.7}")
    private Double temperature;

    @Value("${deepseek.api.max-tokens:1000}")
    private Integer maxTokens;

    @Value("${deepseek.api.timeout:30000}")
    private Integer timeout;

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public DeepSeekApiService() {
        this.restTemplate = new RestTemplate();
        this.objectMapper = new ObjectMapper();
    }

    /**
     * 调用DeepSeek API进行智能对话
     *
     * @param userMessage 用户消息
     * @param userId 用户ID
     * @return AI回复
     */
    public String chat(String userMessage, Long userId) {
        try {
            if (apiKey == null || apiKey.trim().isEmpty()) {
                log.warn("DeepSeek API Key未配置，使用默认回复");
                return getDefaultResponse(userMessage);
            }

            // 构建请求体
            DeepSeekRequest request = buildRequest(userMessage, userId);
            
            // 设置请求头
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(apiKey);
            headers.set("User-Agent", "storytelling-mall/1.0");

            HttpEntity<DeepSeekRequest> entity = new HttpEntity<>(request, headers);

            log.info("调用DeepSeek API: userId={}, message={}", userId, userMessage);
            
            // 发送请求
            ResponseEntity<DeepSeekResponse> response = restTemplate.exchange(
                    apiUrl,
                    HttpMethod.POST,
                    entity,
                    DeepSeekResponse.class
            );

            if (response.getStatusCode() == HttpStatus.OK && response.getBody() != null) {
                DeepSeekResponse deepSeekResponse = response.getBody();
                if (deepSeekResponse.getChoices() != null && !deepSeekResponse.getChoices().isEmpty()) {
                    String aiReply = deepSeekResponse.getChoices().get(0).getMessage().getContent();
                    log.info("DeepSeek API响应成功: userId={}, reply={}", userId, aiReply);
                    return aiReply;
                }
            }

            log.warn("DeepSeek API响应异常: {}", response.getStatusCode());
            return getDefaultResponse(userMessage);

        } catch (Exception e) {
            log.error("调用DeepSeek API失败: userId={}, error={}", userId, e.getMessage(), e);
            return getDefaultResponse(userMessage);
        }
    }

    /**
     * 构建DeepSeek API请求
     */
    private DeepSeekRequest buildRequest(String userMessage, Long userId) {
        DeepSeekRequest request = new DeepSeekRequest();
        request.setModel(model);
        request.setTemperature(temperature);
        request.setMaxTokens(maxTokens);
        request.setStream(false);

        // 构建消息列表
        List<DeepSeekMessage> messages = new ArrayList<>();
        
        // 系统提示词
        DeepSeekMessage systemMessage = new DeepSeekMessage();
        systemMessage.setRole("system");
        systemMessage.setContent(getSystemPrompt());
        messages.add(systemMessage);
        
        // 用户消息
        DeepSeekMessage userMsg = new DeepSeekMessage();
        userMsg.setRole("user");
        userMsg.setContent(userMessage);
        messages.add(userMsg);
        
        request.setMessages(messages);
        return request;
    }

    /**
     * 获取系统提示词
     */
    private String getSystemPrompt() {
        return "你是一个专业的电商客服AI助手，名字叫小智。你的任务是帮助用户解决购物相关的问题。\n\n" +
                "请遵循以下规则：\n" +
                "1. 保持友好、专业的语调\n" +
                "2. 优先提供准确、有用的信息\n" +
                "3. 如果不确定答案，建议用户联系人工客服\n" +
                "4. 对于商品、订单、支付、售后等问题要给出具体的解决方案\n" +
                "5. 回复要简洁明了，不要过于冗长\n" +
                "6. 如果用户表达不满，要表示理解并积极解决\n" +
                "7. 可以主动询问更多细节以便更好地帮助用户\n\n" +
                "常见问题处理：\n" +
                "- 商品咨询：提供商品详情、规格、价格等信息\n" +
                "- 订单问题：协助查询订单状态、物流信息\n" +
                "- 支付问题：指导支付流程、解决支付异常\n" +
                "- 售后服务：处理退换货、维修等售后需求\n" +
                "- 账户问题：协助登录、密码重置等\n\n" +
                "请用中文回复，语气要亲切自然。";
    }

    /**
     * 获取默认回复（当API调用失败时使用）
     */
    private String getDefaultResponse(String userMessage) {
        String lowerMessage = userMessage.toLowerCase();
        
        if (lowerMessage.contains("商品") || lowerMessage.contains("产品") || lowerMessage.contains("价格")) {
            return "您好！关于商品信息，您可以在商品详情页查看详细的产品介绍、规格参数和用户评价。如需了解特定商品，请提供商品名称或编号，我会为您详细介绍。";
        }
        
        if (lowerMessage.contains("订单") || lowerMessage.contains("发货") || lowerMessage.contains("物流")) {
            return "关于订单问题，您可以在'我的订单'中查看订单状态和物流信息。如需查询具体订单，请提供订单号。一般情况下，订单会在24小时内发货。";
        }
        
        if (lowerMessage.contains("支付") || lowerMessage.contains("付款") || lowerMessage.contains("退款")) {
            return "我们支持微信支付、支付宝等多种支付方式。支付遇到问题时，请检查网络连接或联系银行。退款一般在3-7个工作日内到账。";
        }
        
        if (lowerMessage.contains("退货") || lowerMessage.contains("换货") || lowerMessage.contains("售后")) {
            return "我们提供7天无理由退货服务。如需退换货，请在'我的订单'中申请售后服务，或联系在线客服。请保持商品完好并提供相关凭证。";
        }
        
        return "您好！我是智能客服小智，很高兴为您服务。请详细描述您遇到的问题，我会尽力为您解答。如需人工客服，请回复'转人工'。";
    }

    /**
     * DeepSeek API请求实体
     */
    @Data
    public static class DeepSeekRequest {
        private String model;
        private List<DeepSeekMessage> messages;
        private Double temperature;
        @JsonProperty("max_tokens")
        private Integer maxTokens;
        private Boolean stream;
    }

    /**
     * DeepSeek消息实体
     */
    @Data
    public static class DeepSeekMessage {
        private String role;
        private String content;
    }

    /**
     * DeepSeek API响应实体
     */
    @Data
    public static class DeepSeekResponse {
        private String id;
        private String object;
        private Long created;
        private String model;
        private List<DeepSeekChoice> choices;
        private DeepSeekUsage usage;
    }

    /**
     * DeepSeek选择实体
     */
    @Data
    public static class DeepSeekChoice {
        private Integer index;
        private DeepSeekMessage message;
        @JsonProperty("finish_reason")
        private String finishReason;
    }

    /**
     * DeepSeek使用量实体
     */
    @Data
    public static class DeepSeekUsage {
        @JsonProperty("prompt_tokens")
        private Integer promptTokens;
        @JsonProperty("completion_tokens")
        private Integer completionTokens;
        @JsonProperty("total_tokens")
        private Integer totalTokens;
    }
}