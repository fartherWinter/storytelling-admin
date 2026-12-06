# 商城AI客服 - DeepSeek API集成指南

## 概述

本项目已成功集成DeepSeek AI模型，为商城提供智能客服功能。通过DeepSeek的强大语言理解能力，AI客服可以更准确地理解用户问题并提供专业的回复。

## 功能特性

### ✨ 核心功能
- **智能对话**: 基于DeepSeek大语言模型的自然语言理解
- **专业客服**: 针对电商场景优化的对话能力
- **自动降级**: API调用失败时自动切换到关键词匹配
- **会话管理**: 完整的用户会话生命周期管理
- **知识库**: 智能问答和FAQ系统
- **人工转接**: 复杂问题智能转接人工客服

### 🔧 技术特性
- **高可用**: 多重降级机制确保服务稳定
- **可配置**: 灵活的参数配置和系统提示词
- **监控友好**: 完整的日志记录和错误处理
- **性能优化**: 合理的超时设置和资源管理

## 快速开始

### 1. 获取DeepSeek API密钥

1. 访问 [DeepSeek开放平台](https://platform.deepseek.com/)
2. 注册账号并完成实名认证
3. 创建API密钥
4. 复制密钥备用

### 2. 配置应用

在 `storytelling-service/src/main/resources/application.yml` 中配置：

```yaml
deepseek:
  api:
    key: "your-deepseek-api-key-here"  # 替换为你的API密钥
    url: "https://api.deepseek.com/v1/chat/completions"
    model: "deepseek-chat"
    temperature: 0.7
    max-tokens: 500
    timeout: 10000
```

### 3. 执行数据库脚本

```sql
-- 执行AI客服相关表结构
source docs/mall_ai_customer.sql
```

### 4. 启动服务

```bash
# 启动storytelling-service模块
cd storytelling-service
mvn spring-boot:run
```

## API接口使用

### 发送消息

```http
POST /api/mall/ai-customer/send-message
Content-Type: application/json

{
  "sessionId": 1,
  "message": "这个商品有什么优势？",
  "userId": 1001
}
```

### 智能问答

```http
POST /api/mall/ai-customer/intelligent-qa
Content-Type: application/json

{
  "question": "如何申请退货？",
  "userId": 1001
}
```

### 创建会话

```http
POST /api/mall/ai-customer/create-session
Content-Type: application/json

{
  "userId": 1001,
  "source": "web"
}
```

## 系统架构

```
┌─────────────────┐    ┌──────────────────┐    ┌─────────────────┐
│   前端界面      │───▶│   API控制器      │───▶│   业务服务层    │
└─────────────────┘    └──────────────────┘    └─────────────────┘
                                                         │
                                                         ▼
┌─────────────────┐    ┌──────────────────┐    ┌─────────────────┐
│   数据库存储    │◀───│   数据访问层     │◀───│  DeepSeek API   │
└─────────────────┘    └──────────────────┘    └─────────────────┘
```

## 核心组件

### 1. DeepSeekApiService
- **位置**: `com.chennian.storytelling.service.ai.DeepSeekApiService`
- **功能**: DeepSeek API调用封装
- **特性**: 自动降级、错误处理、日志记录

### 2. MallAiCustomerServiceImpl
- **位置**: `com.chennian.storytelling.service.impl.MallAiCustomerServiceImpl`
- **功能**: AI客服业务逻辑实现
- **特性**: 会话管理、消息处理、智能匹配

### 3. MallAiCustomerController
- **位置**: `com.chennian.storytelling.api.controller.mall.MallAiCustomerController`
- **功能**: AI客服API接口
- **特性**: RESTful API、参数验证、响应封装

## 配置说明

### 必需配置

| 配置项 | 说明 | 默认值 | 示例 |
|--------|------|--------|------|
| `deepseek.api.key` | API密钥 | 无 | `sk-xxx...` |
| `deepseek.api.url` | API地址 | DeepSeek官方地址 | `https://api.deepseek.com/v1/chat/completions` |

### 可选配置

| 配置项 | 说明 | 默认值 | 范围 |
|--------|------|--------|------|
| `deepseek.api.model` | 模型名称 | `deepseek-chat` | `deepseek-chat`, `deepseek-coder` |
| `deepseek.api.temperature` | 创造性参数 | `0.7` | `0.0-1.0` |
| `deepseek.api.max-tokens` | 最大令牌数 | `500` | `1-4096` |
| `deepseek.api.timeout` | 超时时间(ms) | `10000` | `1000-30000` |

## 测试

### 单元测试

```bash
# 运行DeepSeek API服务测试
mvn test -Dtest=DeepSeekApiServiceTest
```

### 集成测试

```bash
# 设置真实API密钥环境变量
export DEEPSEEK_API_KEY="your-real-api-key"

# 运行完整测试套件
mvn test
```

## 监控和日志

### 日志配置

```yaml
logging:
  level:
    com.chennian.storytelling.service.ai: DEBUG
    com.chennian.storytelling.service.impl.MallAiCustomerServiceImpl: INFO
```

### 关键日志

- **API调用**: `DeepSeek API调用: 用户ID={}, 消息={}`
- **降级处理**: `DeepSeek API调用失败，使用默认回复`
- **错误处理**: `DeepSeek API异常: {}`

## 故障排查

### 常见问题

1. **API密钥无效**
   - 检查密钥是否正确配置
   - 确认密钥是否已激活
   - 检查账户余额

2. **请求超时**
   - 调整 `timeout` 配置
   - 检查网络连接
   - 确认API服务状态

3. **回复质量不佳**
   - 调整 `temperature` 参数
   - 优化系统提示词
   - 增加 `max-tokens` 限制

### 调试模式

```yaml
logging:
  level:
    com.chennian.storytelling.service.ai.DeepSeekApiService: DEBUG
```

## 性能优化

### 建议配置

- **生产环境**: `temperature=0.3`, `max-tokens=300`
- **开发环境**: `temperature=0.7`, `max-tokens=500`
- **超时设置**: 根据网络环境调整，建议5-15秒

### 缓存策略

- 考虑对常见问题实现缓存
- 使用Redis缓存热门问答
- 实现会话级别的上下文缓存

## 安全注意事项

1. **API密钥安全**
   - 不要在代码中硬编码密钥
   - 使用环境变量或配置中心
   - 定期轮换API密钥

2. **数据隐私**
   - 不要发送敏感用户信息
   - 实现数据脱敏机制
   - 遵守数据保护法规

3. **访问控制**
   - 实现API调用频率限制
   - 添加用户身份验证
   - 监控异常调用模式

## 扩展功能

### 计划中的功能

- [ ] 多轮对话上下文管理
- [ ] 情感分析和情绪识别
- [ ] 多语言支持
- [ ] 语音转文字集成
- [ ] 图片识别和处理
- [ ] 个性化推荐集成

### 自定义扩展

1. **自定义提示词**
   - 修改 `DeepSeekApiService.getSystemPrompt()` 方法
   - 根据业务场景调整提示内容

2. **多模型支持**
   - 扩展支持其他AI模型
   - 实现模型选择策略

## 支持和反馈

如有问题或建议，请通过以下方式联系：

- 📧 邮箱: support@example.com
- 🐛 问题反馈: [GitHub Issues](https://github.com/your-repo/issues)
- 📖 文档: [项目文档](./mall-ai-customer-service.md)

---

**最后更新**: 2025-01-27  
**版本**: v1.0.0  
**作者**: chennian