# DeepSeek API集成指南

## 概述

本文档介绍如何在商城AI客服系统中集成DeepSeek API，实现更智能的对话功能。

## 功能特性

### 1. 智能对话
- 基于DeepSeek大语言模型的自然语言理解
- 上下文感知的对话能力
- 专业的电商客服场景优化

### 2. 自动降级
- API调用失败时自动切换到关键词匹配
- 确保服务的高可用性
- 无缝的用户体验

### 3. 可配置参数
- 支持多种模型选择
- 可调节的温度参数
- 灵活的令牌数量控制

## 配置说明

### 1. API密钥配置

#### 方式一：环境变量（推荐）
```bash
# Linux/Mac
export DEEPSEEK_API_KEY="your-api-key-here"

# Windows
set DEEPSEEK_API_KEY=your-api-key-here
```

#### 方式二：配置文件
在 `storytelling-service/src/main/resources/application.yml` 中配置：
```yaml
deepseek:
  api:
    key: your-api-key-here
```

### 2. 完整配置参数

```yaml
deepseek:
  api:
    # API密钥
    key: ${DEEPSEEK_API_KEY:}
    # API接口地址
    url: ${DEEPSEEK_API_URL:https://api.deepseek.com/v1/chat/completions}
    # 使用的模型
    model: ${DEEPSEEK_MODEL:deepseek-chat}
    # 温度参数（0-1，控制回复的随机性）
    temperature: ${DEEPSEEK_TEMPERATURE:0.7}
    # 最大令牌数
    max-tokens: ${DEEPSEEK_MAX_TOKENS:1000}
    # 请求超时时间（毫秒）
    timeout: ${DEEPSEEK_TIMEOUT:30000}
```

### 3. 参数说明

| 参数 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| key | String | 空 | DeepSeek API密钥 |
| url | String | https://api.deepseek.com/v1/chat/completions | API接口地址 |
| model | String | deepseek-chat | 使用的模型名称 |
| temperature | Double | 0.7 | 温度参数，控制回复的随机性和创造性 |
| max-tokens | Integer | 1000 | 单次回复的最大令牌数 |
| timeout | Integer | 30000 | 请求超时时间（毫秒） |

## 获取API密钥

### 1. 注册DeepSeek账号
1. 访问 [DeepSeek官网](https://www.deepseek.com/)
2. 点击注册按钮创建账号
3. 完成邮箱验证

### 2. 获取API密钥
1. 登录DeepSeek控制台
2. 进入API管理页面
3. 创建新的API密钥
4. 复制密钥并妥善保存

### 3. 充值和计费
- DeepSeek采用按使用量计费
- 建议先充值少量金额进行测试
- 生产环境需要根据实际使用量充值

## 使用示例

### 1. 基本对话
```java
// 用户发送消息
MallAiCustomerParam param = new MallAiCustomerParam();
param.setUserId(123L);
param.setContent("我想查询订单状态");

// AI客服回复
MallAiCustomerVo response = aiCustomerService.sendMessage(param);
System.out.println(response.getAiReply());
```

### 2. 智能问答
```java
// 直接调用智能匹配
String question = "如何申请退货？";
Long userId = 123L;
String answer = aiCustomerService.intelligentMatch(question, userId);
System.out.println(answer);
```

## 系统提示词

系统已预设专业的电商客服提示词，包括：

- 角色定位：专业的电商客服AI助手
- 服务规范：友好、专业的语调
- 业务场景：商品咨询、订单查询、支付问题、售后服务等
- 回复要求：简洁明了、准确有用

## 监控和日志

### 1. 日志配置
```yaml
logging:
  level:
    com.chennian.storytelling.service.ai: INFO
```

### 2. 关键日志
- API调用请求和响应
- 错误信息和异常处理
- 性能指标（响应时间、成功率）

### 3. 监控指标
- API调用成功率
- 平均响应时间
- 令牌使用量
- 错误率统计

## 故障排查

### 1. 常见问题

#### API密钥无效
```
错误信息：Unauthorized
解决方案：检查API密钥是否正确配置
```

#### 请求超时
```
错误信息：Read timed out
解决方案：增加timeout配置或检查网络连接
```

#### 余额不足
```
错误信息：Insufficient balance
解决方案：登录DeepSeek控制台充值
```

### 2. 调试步骤

1. **检查配置**
   ```bash
   # 验证环境变量
   echo $DEEPSEEK_API_KEY
   ```

2. **查看日志**
   ```bash
   # 查看应用日志
   tail -f logs/storytelling-service.log
   ```

3. **测试连接**
   ```bash
   # 使用curl测试API连接
   curl -X POST https://api.deepseek.com/v1/chat/completions \
     -H "Authorization: Bearer your-api-key" \
     -H "Content-Type: application/json" \
     -d '{"model":"deepseek-chat","messages":[{"role":"user","content":"Hello"}]}'
   ```

## 性能优化

### 1. 参数调优
- **temperature**: 客服场景建议设置为0.6-0.8
- **max-tokens**: 根据回复长度需求调整，建议500-1000
- **timeout**: 根据网络环境调整，建议20-30秒

### 2. 缓存策略
- 对常见问题实现本地缓存
- 减少重复API调用
- 提高响应速度

### 3. 限流控制
- 实现用户级别的请求限流
- 防止API配额快速消耗
- 保护系统稳定性

## 安全注意事项

### 1. API密钥安全
- 不要在代码中硬编码API密钥
- 使用环境变量或安全的配置管理
- 定期轮换API密钥

### 2. 数据隐私
- 不要发送敏感用户信息到API
- 遵守数据保护法规
- 实现数据脱敏处理

### 3. 访问控制
- 限制API调用权限
- 实现用户身份验证
- 记录API使用审计日志

## 升级和维护

### 1. 版本更新
- 关注DeepSeek API版本更新
- 测试新版本兼容性
- 逐步升级生产环境

### 2. 模型切换
- 支持多模型配置
- A/B测试不同模型效果
- 根据业务需求选择最优模型

### 3. 成本控制
- 监控API使用量和费用
- 设置预算告警
- 优化提示词减少令牌消耗

## 联系支持

如果在集成过程中遇到问题，可以通过以下方式获取帮助：

- 技术文档：查看DeepSeek官方文档
- 社区支持：参与开发者社区讨论
- 技术支持：联系DeepSeek技术支持团队

---

**注意**：请确保在生产环境中正确配置API密钥，并定期监控API使用情况和费用。