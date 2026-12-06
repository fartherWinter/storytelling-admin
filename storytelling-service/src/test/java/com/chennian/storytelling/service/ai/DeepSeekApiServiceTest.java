package com.chennian.storytelling.service.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DeepSeek API服务测试类
 *
 * @author chennian
 * @date 2025-01-27
 */
class DeepSeekApiServiceTest {

    private DeepSeekApiService deepSeekApiService = new DeepSeekApiService();

    @Test
    void testChatWithEmptyApiKey() {
        // 测试API密钥为空时的降级处理
        String response = deepSeekApiService.chat("你好", 1L);
        assertNotNull(response);
        assertFalse(response.isEmpty());
        System.out.println("Empty API Key Response: " + response);
    }

    @Test
    void testChatWithProductQuestion() {
        // 测试商品相关问题的默认回复
        String response = deepSeekApiService.chat("这个商品怎么样？", 1L);
        assertNotNull(response);
        assertTrue(response.contains("商品") || response.contains("产品"));
        System.out.println("Product Question Response: " + response);
    }

    @Test
    void testChatWithOrderQuestion() {
        // 测试订单相关问题的默认回复
        String response = deepSeekApiService.chat("我的订单什么时候发货？", 1L);
        assertNotNull(response);
        assertTrue(response.contains("订单") || response.contains("发货"));
        System.out.println("Order Question Response: " + response);
    }

    @Test
    void testChatWithPaymentQuestion() {
        // 测试支付相关问题的默认回复
        String response = deepSeekApiService.chat("支付失败了怎么办？", 1L);
        assertNotNull(response);
        assertTrue(response.contains("支付") || response.contains("付款"));
        System.out.println("Payment Question Response: " + response);
    }

    @Test
    void testChatWithAfterSalesQuestion() {
        // 测试售后相关问题的默认回复
        String response = deepSeekApiService.chat("我要退货", 1L);
        assertNotNull(response);
        assertTrue(response.contains("退货") || response.contains("售后"));
        System.out.println("After Sales Question Response: " + response);
    }

    @Test
    void testChatWithGeneralQuestion() {
        // 测试一般问题的默认回复
        String response = deepSeekApiService.chat("你好，我需要帮助", 1L);
        assertNotNull(response);
        assertFalse(response.isEmpty());
        System.out.println("General Question Response: " + response);
    }

    @Test
    void testBuildRequestStructure() {
        // 测试请求构建的基本结构
        DeepSeekApiService service = new DeepSeekApiService();
        
        // 通过反射测试私有方法（仅用于单元测试）
        try {
            java.lang.reflect.Method method = DeepSeekApiService.class.getDeclaredMethod("buildRequest", String.class, Long.class);
            method.setAccessible(true);
            
            DeepSeekApiService.DeepSeekRequest request = 
                (DeepSeekApiService.DeepSeekRequest) method.invoke(service, "测试消息", 1L);
            
            assertNotNull(request);
            assertNotNull(request.getMessages());
            assertEquals(2, request.getMessages().size()); // 系统消息 + 用户消息
            assertEquals("system", request.getMessages().get(0).getRole());
            assertEquals("user", request.getMessages().get(1).getRole());
            assertEquals("测试消息", request.getMessages().get(1).getContent());
            
            System.out.println("Request structure test passed");
        } catch (Exception e) {
            fail("Failed to test request structure: " + e.getMessage());
        }
    }

    @Test
    void testSystemPrompt() {
        // 测试系统提示词
        try {
            java.lang.reflect.Method method = DeepSeekApiService.class.getDeclaredMethod("getSystemPrompt");
            method.setAccessible(true);
            
            String systemPrompt = (String) method.invoke(new DeepSeekApiService());
            
            assertNotNull(systemPrompt);
            assertFalse(systemPrompt.isEmpty());
            assertTrue(systemPrompt.contains("客服"));
            assertTrue(systemPrompt.contains("电商"));
            
            System.out.println("System Prompt: " + systemPrompt.substring(0, Math.min(100, systemPrompt.length())) + "...");
        } catch (Exception e) {
            fail("Failed to test system prompt: " + e.getMessage());
        }
    }

    /**
     * 集成测试 - 需要真实的API密钥
     * 注意：此测试需要设置真实的DEEPSEEK_API_KEY环境变量才能运行
     */
    @Test
    void testRealApiCall() {
        org.junit.jupiter.api.Assumptions.assumeTrue(false,
                "Real API integration requires a separate explicitly configured integration test");
        String apiKey = System.getenv("DEEPSEEK_API_KEY");
        if (apiKey == null || apiKey.trim().isEmpty()) {
            System.out.println("跳过真实API测试 - 未设置DEEPSEEK_API_KEY环境变量");
            return;
        }

        // 创建配置了真实API密钥的服务实例
        // 注意：这里需要通过Spring容器或手动设置配置
        System.out.println("真实API测试需要完整的Spring上下文，建议在集成测试中运行");
    }
}
