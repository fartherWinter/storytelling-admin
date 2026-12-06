# 商城AI客服功能设计文档

## 功能概述

商城AI客服功能是一个智能客服系统，为用户提供7x24小时的在线客服服务。系统集成了自然语言处理、知识库检索、智能问答等技术，能够自动回答用户常见问题，并在必要时转接人工客服。

## 核心功能

### 1. 智能对话
- 支持文本消息交互
- AI自动理解用户意图
- 基于知识库提供准确回答
- 支持上下文对话记忆

### 2. 会话管理
- 自动创建和管理用户会话
- 会话状态跟踪（进行中、已结束、转人工）
- 会话历史记录和查询
- 用户反馈和评分系统

### 3. 知识库系统
- 结构化的问答知识库
- 支持关键词搜索和匹配
- 知识库使用统计和优化
- 动态更新和维护

### 4. 智能转人工
- 自动识别复杂问题
- 关键词触发转人工
- 用户主动申请转人工
- 无缝转接流程

### 5. 个性化服务
- 基于用户历史的个性化回复
- 商品推荐和订单查询
- 购物车信息获取
- 快捷回复选项

## 技术架构

### 系统架构图
```
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│   前端界面      │    │   API网关       │    │   AI客服服务    │
│  (用户交互)     │◄──►│  (请求路由)     │◄──►│  (核心业务)     │
└─────────────────┘    └─────────────────┘    └─────────────────┘
                                                        │
                       ┌─────────────────┐             │
                       │   知识库服务    │◄────────────┤
                       │  (问答匹配)     │             │
                       └─────────────────┘             │
                                                        │
                       ┌─────────────────┐             │
                       │   商品服务      │◄────────────┤
                       │  (商品信息)     │             │
                       └─────────────────┘             │
                                                        │
                       ┌─────────────────┐             │
                       │   订单服务      │◄────────────┤
                       │  (订单查询)     │             │
                       └─────────────────┘             │
                                                        │
                       ┌─────────────────┐             │
                       │   数据库        │◄────────────┘
                       │  (数据存储)     │
                       └─────────────────┘
```

### 核心组件

#### 1. 实体类 (Entity)
- `MallAiCustomerSession`: AI客服会话实体
- `MallAiCustomerMessage`: AI客服消息实体
- `MallAiKnowledgeBase`: AI客服知识库实体
- `MallAiCustomerConfig`: AI客服配置实体

#### 2. 数据传输对象 (DTO)
- `MallAiCustomerServiceDto`: 会话数据传输对象
- `MallAiCustomerMessageDto`: 消息数据传输对象

#### 3. 请求参数 (Param)
- `MallAiCustomerParam`: AI客服请求参数

#### 4. 响应对象 (VO)
- `MallAiCustomerVo`: AI客服响应数据
- `ProductCardVo`: 商品卡片信息
- `OrderCardVo`: 订单卡片信息
- `QuickReplyVo`: 快捷回复选项

#### 5. 数据访问层 (Mapper)
- `MallAiCustomerServiceMapper`: 会话数据访问
- `MallAiCustomerMessageMapper`: 消息数据访问
- `MallAiKnowledgeBaseMapper`: 知识库数据访问
- `MallAiCustomerConfigMapper`: 配置数据访问

#### 6. 业务逻辑层 (Service)
- `MallAiCustomerService`: AI客服核心业务接口
- `MallAiCustomerServiceImpl`: AI客服业务实现

#### 7. 控制器层 (Controller)
- `MallAiCustomerController`: AI客服API控制器

## 数据库设计

### 表结构

#### 1. mall_ai_customer_service (AI客服会话表)
| 字段名 | 类型 | 说明 |
|--------|------|------|
| session_id | varchar(64) | 会话ID (主键) |
| user_id | bigint(20) | 用户ID |
| session_title | varchar(200) | 会话标题 |
| session_status | varchar(20) | 会话状态 |
| session_type | varchar(50) | 会话类型 |
| service_rating | int(1) | 客服评分 |
| user_feedback | text | 用户反馈 |
| session_start_time | datetime | 会话开始时间 |
| session_end_time | datetime | 会话结束时间 |
| create_time | datetime | 创建时间 |
| update_time | datetime | 更新时间 |
| remark | varchar(500) | 备注 |

#### 2. mall_ai_customer_message (AI客服消息表)
| 字段名 | 类型 | 说明 |
|--------|------|------|
| message_id | varchar(64) | 消息ID (主键) |
| session_id | varchar(64) | 会话ID |
| user_id | bigint(20) | 用户ID |
| message_type | varchar(20) | 消息类型 |
| message_content | text | 消息内容 |
| message_format | varchar(20) | 消息格式 |
| additional_data | json | 附加数据 |
| message_status | varchar(20) | 消息状态 |
| ai_model_name | varchar(100) | AI模型名称 |
| ai_response_time | int(11) | AI响应时间 |
| send_time | datetime | 消息发送时间 |
| create_time | datetime | 创建时间 |
| update_time | datetime | 更新时间 |

#### 3. mall_ai_knowledge_base (AI客服知识库表)
| 字段名 | 类型 | 说明 |
|--------|------|------|
| knowledge_id | bigint(20) | 知识库ID (主键) |
| question_category | varchar(100) | 问题分类 |
| question_title | varchar(500) | 问题标题 |
| question_keywords | varchar(1000) | 问题关键词 |
| standard_answer | text | 标准答案 |
| extended_answer | text | 扩展答案 |
| priority | int(11) | 优先级 |
| usage_count | int(11) | 使用次数 |
| match_accuracy | decimal(5,2) | 匹配准确率 |
| status | varchar(20) | 状态 |
| create_by | varchar(100) | 创建人 |
| update_by | varchar(100) | 更新人 |
| create_time | datetime | 创建时间 |
| update_time | datetime | 更新时间 |
| remark | varchar(500) | 备注 |

#### 4. mall_ai_customer_config (AI客服配置表)
| 字段名 | 类型 | 说明 |
|--------|------|------|
| config_id | bigint(20) | 配置ID (主键) |
| config_key | varchar(100) | 配置键 |
| config_value | text | 配置值 |
| config_name | varchar(200) | 配置名称 |
| config_description | varchar(500) | 配置描述 |
| config_group | varchar(50) | 配置分组 |
| data_type | varchar(20) | 数据类型 |
| is_system | tinyint(1) | 是否系统配置 |
| status | varchar(20) | 状态 |
| sort_order | int(11) | 排序 |
| create_by | varchar(100) | 创建人 |
| update_by | varchar(100) | 更新人 |
| create_time | datetime | 创建时间 |
| update_time | datetime | 更新时间 |
| remark | varchar(500) | 备注 |

## API接口文档

### 1. 发送消息
**POST** `/mall/ai-customer/send-message`

请求参数：
```json
{
  "sessionId": "session_123",
  "userId": 1001,
  "messageContent": "我想查询订单状态",
  "messageFormat": "TEXT",
  "sessionType": "ORDER_QUERY",
  "additionalData": {},
  "transferToHuman": false,
  "clientType": "WEB",
  "deviceInfo": "Chrome/91.0"
}
```

响应数据：
```json
{
  "code": 200,
  "message": "success",
  "data": {
    "sessionId": "session_123",
    "messageId": "msg_456",
    "aiReply": "请提供您的订单号，我来帮您查询订单状态",
    "messageFormat": "TEXT",
    "additionalData": {},
    "aiResponseTime": 1200,
    "aiModelName": "gpt-3.5-turbo",
    "suggestTransferToHuman": false,
    "transferReason": null,
    "relatedProducts": [],
    "relatedOrders": [],
    "quickReplies": [
      {
        "text": "查询订单",
        "value": "ORDER_QUERY",
        "type": "ACTION"
      }
    ]
  }
}
```

### 2. 创建会话
**POST** `/mall/ai-customer/session`

请求参数：
- `userId` (Long): 用户ID
- `sessionType` (String, 可选): 会话类型

### 3. 获取会话列表
**GET** `/mall/ai-customer/sessions/user/{userId}`

请求参数：
- `userId` (Long): 用户ID
- `limit` (Integer, 可选): 限制数量，默认10

### 4. 获取消息列表
**GET** `/mall/ai-customer/messages/{sessionId}`

请求参数：
- `sessionId` (String): 会话ID
- `limit` (Integer, 可选): 限制数量，默认50

### 5. 转人工客服
**PUT** `/mall/ai-customer/session/{sessionId}/transfer`

请求参数：
- `sessionId` (String): 会话ID
- `reason` (String, 可选): 转人工原因

### 6. 智能问答
**POST** `/mall/ai-customer/qa`

请求参数：
- `question` (String): 问题
- `category` (String, 可选): 分类

### 7. 获取快捷回复
**GET** `/mall/ai-customer/quick-replies`

请求参数：
- `sessionType` (String, 可选): 会话类型

## 配置说明

### DeepSeek API配置
- `deepseek.api.key`: DeepSeek API密钥
- `deepseek.api.url`: API接口地址
- `deepseek.api.model`: 使用的模型名称
- `deepseek.api.temperature`: 模型温度参数（0-1）
- `deepseek.api.max-tokens`: 最大令牌数
- `deepseek.api.timeout`: 请求超时时间（毫秒）

详细配置说明请参考：[DeepSeek API集成指南](./deepseek-api-integration.md)

### 会话配置
- `session.max_duration`: 会话最大时长
- `session.max_messages`: 会话最大消息数

### 智能对话配置
- 基于DeepSeek大语言模型的自然语言理解
- 专业的电商客服场景优化
- 自动降级机制：API调用失败时切换到关键词匹配
- 可配置的系统提示词和回复参数

### 转人工配置
- `transfer.auto_conditions`: 自动转人工条件

## 部署说明

### 1. 数据库初始化
执行 `sql/mall_ai_customer.sql` 脚本创建相关表结构和初始数据。

### 2. 配置文件
在 `application.yml` 中添加AI客服相关配置：
```yaml
ai:
  customer:
    enabled: true
    model:
      name: gpt-3.5-turbo
      api-key: your-api-key
      base-url: https://api.openai.com/v1
    session:
      max-duration: 1800
      max-messages: 100
```

### 3. 依赖管理
确保项目中包含以下依赖：
- Spring Boot Web
- MyBatis Plus
- MySQL Connector
- Jackson (JSON处理)
- Validation (参数校验)

## 使用示例

### 前端集成示例
```javascript
// 发送消息到AI客服
const sendMessage = async (message) => {
  const response = await fetch('/mall/ai-customer/send-message', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      userId: getCurrentUserId(),
      messageContent: message,
      messageFormat: 'TEXT',
      sessionType: 'GENERAL'
    })
  });
  
  const result = await response.json();
  return result.data;
};

// 创建新会话
const createSession = async (userId, sessionType = 'GENERAL') => {
  const response = await fetch(`/mall/ai-customer/session?userId=${userId}&sessionType=${sessionType}`, {
    method: 'POST'
  });
  
  const result = await response.json();
  return result.data;
};
```

## 扩展功能

### 1. 多语言支持
- 支持中英文对话
- 知识库多语言版本
- 自动语言检测

### 2. 语音交互
- 语音转文字
- 文字转语音
- 语音情感识别

### 3. 图像识别
- 商品图片识别
- 问题图片分析
- OCR文字提取

### 4. 数据分析
- 用户行为分析
- 问题热点统计
- 服务质量评估

## 维护指南

### 1. 知识库维护
- 定期更新常见问题
- 分析用户反馈优化答案
- 监控匹配准确率

### 2. 性能优化
- 数据库索引优化
- 缓存策略实施
- 响应时间监控

### 3. 安全考虑
- 用户输入过滤
- 敏感信息保护
- 访问权限控制

## 常见问题

### Q: 如何提高AI回答的准确性？
A: 1. 完善知识库内容；2. 优化关键词匹配；3. 收集用户反馈持续改进。

### Q: 如何处理高并发场景？
A: 1. 使用连接池；2. 实施缓存策略；3. 考虑消息队列异步处理。

### Q: 如何监控系统运行状态？
A: 1. 添加日志记录；2. 设置性能指标监控；3. 配置告警机制。

---

**文档版本**: v1.0  
**最后更新**: 2024-01-01  
**维护人员**: chennian