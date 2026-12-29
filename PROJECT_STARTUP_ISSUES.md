# Storytelling 项目梳理、启动修复与剩余问题

**2026-12-29 验收入口**：`pwsh -NoProfile -File ./scripts/Run-All.ps1`。本轮用独立 `storytelling-acceptance` 环境联调六个应用和 UI，保留原管理端直连开发方式。见[执行计划](docs/EXECUTION_PLAN.md)、[验收说明](docs/ACCEPTANCE.md)、[服务边界](docs/ARCHITECTURE.md)、[数据库](docs/DATABASE.md)、[接口](docs/API_CONTRACT.md)和[排错](docs/TROUBLESHOOTING.md)。

下文第 1–7 节保留 2026-12-05 至 2026-12-06（Asia/Shanghai）的原始排查记录。历史端口、失败项及测试数量以当时的分支为准，当前范围见[第 8 节](#8-完整可用的验收清单)。

## 1. 2026-12-06 的结论

**已修复多处构建和启动错误，但项目尚未达到“全部功能正常使用”的状态。**

2026-12-06 已使用专属 Docker Compose 环境启动 MySQL、Redis、MongoDB、RabbitMQ，**管理端已完整启动**。20 项真实后端冒烟检查全部通过，覆盖 CORS、验证码、数据库登录、当前用户、菜单、客户 CRUD 和退出后的 token 失效。前端已修复客户字段、菜单及退出契约，浏览器联调结果见第 6 节。

此前根 Maven reactor 的 15 个条目已整体打包通过（跳过测试），独立 workflow 的 26 项 HTTP 契约、安全过滤器链及隔离 H2 引擎测试通过。本轮 common 15 项全部通过，service 31 项中 30 项通过、1 项外部 API 测试跳过；admin 125 项中仍有会议用例的 10 个失败、2 个错误。其余业务模块不能据此认定可用。

不能把前端页面能打开、后端打包成功或者 HTTP 200，当成业务可用的证明。本次没有伪造数据库、登录结果或成功响应，没有批量导入旧 `sql/` 或修改其他项目的容器。开发基线只覆盖系统登录及客户 CRUD，不是完整生产数据库。

### 当时的验证结果

| 检查项 | 结果 | 说明 |
| --- | --- | --- |
| Maven `validate` | 通过 | reactor 模型可解析 |
| 本轮根 reactor `-DskipTests compile` | 通过 | 15 个条目全部编译成功；不代表独立服务已启动 |
| 管理端依赖链 `-pl storytelling-admin -am -DskipTests install` | 通过 | 9 个构建条目全部成功；此命令跳过测试 |
| API、system、report 单独打包 | 通过 | 跳过测试；未验证这些服务真实启动 |
| gateway 单独 `clean package -DskipTests` | 通过 | 修复了无效 Sleuth 导入及 Brave API 调用 |
| 根 reactor 整体 `-DskipTests package` | 通过 | 15 个条目全部成功；跳过测试，不代表全部模块测试通过 |
| 独立 `storytelling-workflow` 编译 | 通过 | 已对齐 Jakarta、真实 Flowable API、Controller / Service 契约 |
| 独立 workflow 全量测试 | 通过 | 26 项，0 失败、0 错误、0 跳过；含 8 项真实 H2 / Flowable 引擎测试 |
| common 全量测试 | 通过 | 本轮重跑 15 项，0 失败、0 错误、0 跳过 |
| service 全量测试 | 通过 | 本轮重跑 31 项，0 失败、0 错误、1 跳过；含 5 项新增登录回归 |
| 新增 admin 启动回归测试 | 通过 | 98 项：91 Mapper 加载、2 认证、2 tracing、1 缓存、2 RocketMQ 默认关闭 |
| admin 全量测试 | 失败 | 本轮 125 项，10 失败、2 错误、0 跳过；失败仍集中在原有会议用例 |
| 前端 `npm run build` | 通过 | 有大于 500 kB 的 chunk 警告 |
| Docker 基础设施 | 通过 | 专属 MySQL / Redis / MongoDB / RabbitMQ 均 healthy |
| admin 真实启动 | 通过 | 日志出现 `Started WebApplication`，监听 `127.0.0.1:8085` |
| 后端真实冒烟 | 通过 | 20 项检查；验证码、登录、菜单、MySQL 客户 CRUD、退出失效及 CORS |
| 浏览器真实闭环 | 通过 | 12 组检查；含 11 条客户分页、字段 / 类型 / 状态筛选、CRUD、菜单、退出及两种视口 |
| 其余业务 / 资源级权限 | 未通过验收 | 生产 schema、资源授权及多项实现仍有缺口 |

service 跳过的是需要真实外部 AI API 的测试，没有发起付费 API 调用。单元测试中的 Mapper mock 不代表 SQL 已在真实数据库验证。

本轮已重跑 admin 依赖链全量测试及真实启动。workflow 的 H2 测试是前轮证据，只验证隔离的引擎及服务配置，不是独立应用、MySQL、表单持久化或 UI 联调验收。

## 2. 项目结构与启动入口

根目录是 Maven 聚合工程，不能作为一个单体入口直接启动。当前根 reactor 共 15 个条目，包含父工程和安全子模块。

| 模块 | 用途 / 主类 | dev 端口或路径 |
| --- | --- | --- |
| `storytelling-common` | 工具、缓存、性能监控、分片 | 类库 |
| `storytelling-bean` | 实体、DTO、VO | 类库 |
| `storytelling-dao` | Mapper、SQL XML | 类库 |
| `storytelling-service` | 共享业务、内嵌工作流等 | 类库 |
| `storytelling-security/*` | 管理端及 API 认证 | 类库 |
| `storytelling-admin` | `com.chennian.storytelling.admin.WebApplication` | 8085 |
| `storytelling-api` | `com.chennian.storytelling.api.StorytellingApplication` | 8085，与 admin 冲突 |
| `storytelling-system` | `SystemServiceApplication` | 8081，context-path `/system` |
| `storytelling-report` | `ReportCenterApplication` | 8084，context-path `/report` |
| `storytelling-workflow` | 独立 `WorkflowApplication` | 8083，context-path `/`，Controller 前缀 `/workflow` |
| `gateway` | `GatewayApplication` | 8100 |
| `storytelling-ui` | Vue 3、Vite、Element Plus | 3000，单独 npm 工程 |

`storytelling-product`、`storytelling-user`、`storytelling-payment`、`storytelling-inventory` 目录不在当前根 reactor 中，本次不能据此认定它们已经通过构建。

建议先打通 **UI → admin → MySQL / Redis**，再按业务需要接入独立服务。admin 已依赖共享 service 中的 Flowable 引擎；不启动独立 `storytelling-workflow` 也不能省去 admin 的数据库。

前端开发代理当前为：

- `/api/**`：去掉 `/api` 前缀，转发到 admin `127.0.0.1:8085`。
- `/api/report/api/**`：优先转发到独立 report `127.0.0.1:8084`。
- 这只是 Vite 开发代理，生产静态部署还需要单独配置反向代理。

## 3. 已修复的问题

### 3.1 构建与公共模块

- 根 POM 补充 springdoc 版本管理；工作流 MySQL 依赖改用现代坐标。
- 移除 API 重复的旧 JUnit 依赖，补齐 Boot 测试依赖和 Surefire 3.2.5，使 JUnit 5 测试实际执行。
- 开启 Java 编译器 `parameters`，修复 Spring 接口无法反射获取部分 `@RequestParam` / `@PathVariable` 参数名的问题。IDE 编译也应启用参数名保留。
- 修正 ShardingSphere 依赖和算法类名；分片配置改为显式启用，避免默认加载含占位数据源的实现。
- 修复性能测试配置、指标、枚举和边界检查，补充回归测试。

**分片默认关闭不等于分片功能已完成。** `storytelling.sharding.enabled=true` 路径仍需配置真实数据源并验收。

### 3.2 管理端真实启动

按实际启动日志修复了以下阻塞：

| 原因 | 修改 |
| --- | --- |
| admin 和共享 service 的 WebSocket 配置同名、重复注册 | admin 扫描排除共享配置，保留一个入口 |
| 两套 tracing 配置重名 | admin 保留 `TracingConfiguration`，排除旧 `TracingConfig` |
| SKU / Favorite 包声明为 `impl`，目录和实际 JAR 条目为 `Impl` | 对齐包声明，修复 Windows 构建产物类加载失败 |
| 已有 `Tracing`，但缺少供会议组件注入的 `Tracer` | 明确注册 `tracing.tracer()` |
| 会议拦截器仍使用 `javax.servlet`，没有覆盖 Boot 3 的 Jakarta 方法 | 改为 Jakarta 并添加 `@Override`；修正拦截路径 |
| JVM 定时任务 SpEL 引用不存在的 `jvmConfig` 名称 | 改为直接读取配置属性 |
| 性能监控组件同时由 `@Component` 和 `@Bean` 注册 | 移除重复工厂方法，保留组件注册 |
| 基础版、增强版会议服务都匹配父类注入 | WebSocket 明确使用增强版，与 REST 操作共享实例 |

新增 `TracingConfigurationTest` 的 2 项测试覆盖 Tracer 注入及整组性能监控配置。它们不是完整应用启动测试，不连接数据库。

admin dev 配置增加 `SERVER_PORT`、`DB_URL`、`REDIS_HOST`、`REDIS_PORT`、`RABBITMQ_HOST`、`RABBITMQ_PORT`、`NACOS_SERVER_ADDR` 覆盖入口；Redis / RabbitMQ 客户端主机从 `0.0.0.0` 改为 `127.0.0.1`。

Docker 续修中按真实启动日志继续处理：

- 90 份 Mapper XML 中 57 份旧实体包名、非持久化对象标量映射、缺失 Hrm SQL 片段及 InventoryLog 注解 XML 转义；新增 91 项无数据库加载检查。用户详情改为实际部门关联及角色集合映射。加载通过不代表所有业务 SQL 已在 MySQL 执行。
- Redis 改用本地随机密码；缓存配置明确 L1 / L2 `Qualifier`，移除工作流缓存的重复主候选。
- RocketMQ 改为 `storytelling.rocketmq.enabled=true` 时才初始化，并注册 shutdown；没有部署或验收 enabled 路径。
- admin 同时排除未配置的微信支付实现，未启用支付、证书或真实交易。
- 移除 admin 及其五个共享依赖模块中的 Sleuth，显式声明 Brave HTTP 依赖。最终 JAR 无 Sleuth，不关闭兼容性校验。其他入口仍有旧依赖，Zipkin 投递及分布式传播未验收。
- 新增全路径 Sa-Token 登录检查，匿名 / 无效 / 已退出 token 返回 HTTP 401；仅放行登录、验证码和错误入口，禁用 cookie 读取。此项不是完整的资源级授权。
- 登录正常状态按 Integer `0` 比较，验证码 null 安全；真实数据库登录通过。当前仍沿用旧 salted-MD5 合约，不宣称适合生产。

仓库原有 `allow-bean-definition-overriding: true` 未被本次新增为规避手段；当前冲突按组件归属处理，未通过关闭认证掩盖。

### 3.3 业务层与接口

- 项目、质量、库存、工作流表单、报表、MQ 及商城调用对齐实际模型、方法、分页字段和返回类型，使 service、API、admin 可以编译。
- 补齐 SKU / 收藏服务缺失的接口实现或委托；补充 SKU Mapper XML。库存增减使用数据库原子更新；默认 SKU 校验商品归属，禁止自复制配置。
- 收藏、SKU、质量等导出改为真实 CSV / XLSX 内容，增加 POI OOXML 运行依赖和测试，限制最大导出行数为 10000。
- 新增评价点赞记录的增量迁移 `sql/mall_review_like.sql`，以 `(review_id, user_id)` 唯一约束防重复；只有点赞记录实际增删成功才修改计数，失败抛异常以触发事务回滚。
- 供应链订单履约、交付等部分统计改用查询；缺少数据来源的成本指标显式报错，不返回固定百分比。
- 修正 AI 客服部分查询、日期范围和 Controller 签名；没有将现有不一致的 schema 自动导入。
- 统一当前用户 ID / 用户名从已认证 Sa-Token 会话取得，不依赖前端自报身份头；登录保存会话用户名，当前用户接口查询实际用户。
- 尚未实现的用户 / 部门数据范围策略，对非管理员明确拒绝，不默认放行。
- 独立 system 模块修正模型字段、返回类型、唯一性检查等编译错误。

**导出接口契约：** 新的 `TabularExport` 返回 Base64 `data:` URL，包含实际文件内容，不是服务器下载路径。调用方应按该契约下载；不能再按 `/exports/...` 静态文件地址理解。真实数据规模、授权和浏览器下载仍需联调。

### 3.4 前端与网关

- 修复不存在的资源和图标导出、缺失 API 命名导出，生产构建通过。
- Axios 修复 token 清理、字符串 / 数字成功码兼容、登录跳转和取消确认框异常。
- 登录页增加验证码失败重试与提交保护；未知路由正常回退。
- 对齐部分 ERP、系统用户、工作流、独立报表路径、HTTP 方法、分页参数、响应读取和 Blob 下载。
- 盘点计划、调拨单、单任务挂起 / 恢复等没有对应实现的操作显式报“不支持”，没有补空函数假装成功；批量转派也不再调用只记录日志的实现。
- gateway 移除不存在的 Sleuth 导入，改用 Brave `finish()`，单次结束 Span，正确读取路由对象并处理默认 HTTP 状态。
- 本轮客户页统一使用 `customerId/customerCode/customerName/customerType/contactPerson/contactPhone`，类型值为 `1/2/3/4`；新增必填客户编码，校验写入结果、删除取消及重复提交状态，修复筛选、详情、编辑和状态切换。
- 侧栏使用 `/sys/login/getRouters` 的真实路由树，不再把菜单组件字符串动态注册为 Vue 组件；叶子节点 `children: null` 安全处理。用户名读取真实当前用户，退出先调用服务端注销。
- 本地启动仅允许 `127.0.0.1:3000` / `localhost:3000` 两个 CORS 来源，真实预检通过且不可信来源 HTTP 403；未设通配来源。

### 3.5 独立工作流续修（2026-12-06）

- 使用模块已有的 `WorkflowResponseDTO`，移除不存在的 `AjaxResult` 引用；Servlet / Validation 改为 Jakarta。成功消息与 String 类型响应数据分开处理，避免导出内容落入消息字段。
- Controller 对齐实际部署、实例、任务、历史和资源 API，复用 `WorkflowUtils` 映射引擎对象；下载直接流式传输并关闭输入流。
- 保留部署分类 / 租户、流程和任务状态筛选、流程定义统计筛选、审批变量、操作人及备注；不通过删除参数绕过编译。
- 修正退回操作中 `reason` / `userId` 的传参顺序，使用真实的活动状态迁移返回目标节点；保存任务表单变量不会顺便完成任务。
- 批量完成任务在 Spring 事务中执行；H2 实测后续任务失败时，先前完成操作及评论均回滚。
- 移除重复的引擎配置和监听器工厂，保留 `FlowableConfig` 及监听器组件；使用标准引擎表名，不再硬编码未验证的 `FLOWABLE_` 前缀。数据库更新策略及异步执行器读取配置。
- 移除三个重复的任务路由，修正独立服务的双 `/workflow` 前缀；补上可执行 Boot JAR 的 `repackage` 配置。
- Spring Security 改为 `SecurityFilterChain`，业务端点要求认证，保留 CSRF 保护。3 项真实过滤器链测试覆盖匿名拒绝、无 CSRF 拒绝和认证后携带 CSRF 的请求。
- 错误交给统一异常处理器，分别返回 HTTP 400 / 403 / 404 / 500；未实现的提醒投递返回 HTTP 501，不再仅设置变量就宣称提醒成功。分页参数校验范围和偏移溢出。
- 修正监听器中当前活动名称的 API；Flowable 6.8 的 `DelegateTask` 不暴露删除原因，该值保持未知，不伪造引擎原因。日期格式化器改为线程隔离。

新增测试共 26 项：15 项 Controller 契约、3 项安全过滤器链、8 项真实引擎测试。引擎测试覆盖部署、发起、审批、完成、历史、租户和分类保存、挂起 / 激活及筛选、实际退回、转办备注和批量失败回滚。没有连接项目 MySQL 或导入仓库 SQL。

## 4. 当时的主要问题

### 原 P0-1：数据库连接和 admin 启动阻塞已解除

`./scripts/Start-Dev.ps1` 管理专属 `storytelling-dev` Compose 项目，四项健康，端口仅绑定本机：

| 服务 | 宿主机地址 |
| --- | --- |
| MySQL 8.4 | `127.0.0.1:13306` |
| Redis 7 | `127.0.0.1:16379` |
| MongoDB 7 | `127.0.0.1:27018` |
| RabbitMQ 4 AMQP / management | `127.0.0.1:5672` / `15672` |

admin 日志已出现 `Started WebApplication`，监听 `127.0.0.1:8085`。共享 Flowable 引擎已经在 MySQL 建立自己的引擎表；这不等于独立 `WorkflowApplication` 完整启动验收。

### P0-2：开发基线已建立，完整生产数据库仍缺失

- README 要求的 `sql/storytelling.sql` 不存在。
- `dev/database/V001__system_baseline.sql` 和 `V002__customer_baseline.sql` 已实际执行，覆盖系统基础表、部门 / 管理员 / 角色 / ERP 客户菜单及客户表；商城和其他业务核心表仍未覆盖。
- `dev_schema_version` 记录迁移文件名与 SHA-256，重复运行保留数据，拒绝修改已执行迁移；管理员仅在 ID 1 不存在时初始化。
- 多个业务 SQL 重复建表且包含 `DROP TABLE`，不得对现有库批量执行。
- `.gitignore` 为 `dev/database/*.sql` 及前轮点赞迁移保留例外；没有一并纳入所有本地 SQL。随机凭据和运行产物位于忽略的 `.local/`。
- AI 客服 SQL 的 session/message 主键、状态类型、字段名与实体和部分 Mapper 不一致，并引用缺失的表；需要统一版本后迁移。

开发迁移及客户 CRUD 已在专属 Docker 库验证。生产仍应提供完整正式迁移，不能将最小开发基线当作整套生产 schema。MySQL DDL 非事务型，失败迁移需前向修复，不自动清库重建。

### 原 P0-3：独立工作流编译阻塞已解除，运行验收仍待完成

2026-12-06 已编译和打包通过，26 项新增测试全部通过，修复见 3.5。不能据此把独立服务标为完整可用：

- 尚未在项目 MySQL、Redis、Nacos 环境启动完整 `WorkflowApplication`；旧 Flowable UI / Sleuth / Springfox 依赖与 Boot 3 的完整运行兼容性仍需验证。
- `WorkflowFormServiceImpl` 仍使用内存 Map；任务表单映射、历史、条件导出和权限有示例逻辑，不具备可验收的数据库持久化闭环。
- 独立服务仍使用 Spring Security，与 admin 的 Sa-Token 身份、权限和租户契约尚未统一；客户端传入的用户 ID、候选组仍需与可信认证身份绑定并验证资源级授权。3 项过滤器测试不等于完成业务授权。
- 提醒调度 / 投递未实现，接口显式返回 HTTP 501。监听器仍有日志及 TODO 业务，不纳入此次引擎闭环的验收结论。
- 已移除双前缀，实际业务地址为 `http://127.0.0.1:8083/workflow/...`；前端当前仍以 admin 内嵌工作流为主，未自动切换到独立服务。

### P1-1：管理端全量测试失败，会议功能不能按已恢复验收

本次修复了 standalone MockMvc 错误套用 Spring Security、但没有创建过滤器链的测试初始化方式。它现在能执行实际控制器请求，**不代表覆盖了授权**。

本轮 admin 全量 125 项：113 项通过、10 项失败、2 项错误。新增的 98 项启动相关测试全部通过，原会议组仍为 27 项中 10 失败、2 错误。失败主要涉及：

- 测试预期 HTTP 400 / 403 / 404 / 500，但控制器部分逻辑返回 HTTP 200 + 业务失败码。
- 加入房间测试缺少 DTO 必填的 `roomId` / `displayName`。
- 更新、关闭房间测试没有准备房间存在性查询。
- `/monitoring/memory` 没有对应端点。
- 所谓并发创建测试只是并发设置 mock，并未实际创建房间，触发无用桩错误。

不能通过跳过整组测试、放宽 Mockito 校验或把失败预期改成无条件成功来验收。还需统一 HTTP / 业务码契约，重建真实的成功、异常、权限和并发用例。

会议代码另有单参数 `hasPermission(...)` 表达式、缓存条件使用 `#result.body.success` 而实际返回直接响应体、固定“测试覆盖率”、模拟压测等待核对项；它们不因新增启动测试通过而变成可用。

### P1-2：基础 CRUD 的前后端契约仍不完整

| 范围 | 已发现的问题 |
| --- | --- |
| ERP 客户 | 字段及类型已对齐，真实后端 CRUD 通过；统计、跟进仍含模拟数据，不在验收范围 |
| ERP 商品 / 供应商 | 页面使用 `id/name/code` 等，后端使用 `productId/...`；新增、编辑、筛选仍存在字段 / 枚举差异，且开发基线无对应表 |
| 系统用户 | 页面部分字段为 `username/realName/phone`，实体为 `userName/nickName/phoneNumber` |
| 密码重置 | 前端仍请求错误路径且未提交新密码；后端服务当前直接写入传入密码，与登录的盐值 + hash 规则不一致 |
| 部门 / 用户服务 | 仍有查询方法直接返回 `null` 或空集合；非管理员数据范围策略未完成 |
| 库存 | 页面“盘点计划 / 调拨单”与直接库存明细操作不是同一种业务；不能机械绑定 |
| 工作流 | `/sys/v1/workflow`、`/sys/workflow`、`/workflow` 并存，任务状态操作、认证和响应体仍需统一 |
| 独立 system | context-path 与 Controller 均带 `/system`，存在双前缀；运行时扫描边界未验证 |
| 报表 | 模板、生成和下载部分已对齐，但真实文件及独立服务联调尚未验证 |

应以一条真实的“新增 → 查询 → 修改 → 删除”闭环逐页验收，而不是只检查函数能导入。

### P1-3：商城和新增 AI 功能仍有占位 / SQL 缺口

- 评价 String 用户名重载仍存在固定成功、hash 派生用户 ID；部分自定义 Mapper 未实现 SQL，图片 / 视频上传地址及可评价商品仍有占位。
- 收藏推荐 Mapper 的 Page 与 limit/offset 重载共用同一 XML statement，参数集合不同，存在绑定失败风险。
- AI 客服仅部分查询已对齐；会话、消息、知识库、配置表与旧 SQL 尚未统一，不能按真实客服闭环验收。
- 成本类供应链指标缺少来源，显式失败是当前边界，不是该功能已经实现。

### P1-4：部署配置仍需统一

- API / admin 默认同用 8085；同时启动须分配端口并调整路由。
- 网关 dev 配置仍依赖 Nacos；`server.servlet.context-path` 不应被当作 reactive 网关已生效的 `/api` 前缀。
- 共享 service 中存在 `application.yml`，包含应用级端口、profile、上下文及 AI 测试默认值，存在类路径配置污染风险。
- 上传、二维码、报表路径仍有 `E:/`、用户桌面、`/data/reports` 等机器相关配置。
- admin 已移除旧 Sleuth 并完整启动；其他应用入口仍显式依赖 Sleuth，独立服务的 Flowable UI / Springfox 等运行组合仍未验收。现有 Brave bean 不等于完成 Micrometer 迁移。
- 开发默认凭据 / JWT 配置不应直接用于部署；真实密钥仅放本地忽略的 secrets 配置或环境变量，不写入报告或提交。

## 5. 复现和启动步骤

### 5.1 构建与测试

在仓库根目录执行：

```powershell
mvn -B -ntp validate
mvn -B -ntp -DskipTests compile
mvn -B -ntp -pl storytelling-admin -am -DskipTests install
mvn -B -ntp -pl storytelling-common,storytelling-service test
mvn -B -ntp -pl storytelling-admin test
mvn -B -ntp -pl storytelling-workflow test
mvn -B -ntp -pl gateway -DskipTests package
mvn -B -ntp -pl storytelling-api,storytelling-system,storytelling-report,storytelling-workflow -DskipTests package
mvn -B -ntp -DskipTests package
```

本轮根 reactor 15 个条目 compile 通过；admin 全量仍因会议用例失败退出。workflow 的 26 项测试及根 reactor 整体打包为前轮通过证据。`-DskipTests` 只用于定位构建，不是验收通过的替代。admin 运行时 JAR 可能被 Windows JVM 锁定，重建应使用下方 `-Restart` 脚本先停止本项目进程。

前端：

```powershell
Set-Location storytelling-ui
npm run build
npm run dev -- --host 127.0.0.1 --port 3000 --strictPort
```

本机依赖已存在，没有重新安装；干净 checkout 先执行 `npm ci`。当前已有开发服务在 3000，不必重复启动。

### 5.2 Docker 开发环境与 admin

需 Docker Desktop Linux、Java / Maven 及 PowerShell 7，在仓库根目录运行：

```powershell
./scripts/Start-Dev.ps1 -InfraOnly
./scripts/Start-Dev.ps1
./scripts/Test-Dev.ps1
```

首条命令启动四项基础设施并执行开发迁移；第二条构建并在后台启动 admin，最多等待 180 秒确认完整 `Started WebApplication`；第三条执行真实后端冒烟。

代码更新后用 `./scripts/Start-Dev.ps1 -Restart`。仅配置变更且 JAR 已最新时可加 `-SkipBuild`。脚本只核对并停止自己记录的本项目 JAR 进程及 JVM 子进程；端口被其他进程占用则报错，不盲杀。

凭据随机生成一次并保存于忽略的 `.local/dev-credentials.json`，登录用户名为 `admin`，密码在本地 `AdminPassword` 字段。不要提交或在聊天粘贴。已有 Docker volumes 需与凭据文件一起保留，删除文件不会重置库内密码。

开发环境启用 `dev,local`，Nacos discovery 关闭、RocketMQ 默认关闭、支付实现不扫描；没有部署 Zipkin 或独立服务。仅验证码及登录是匿名入口，业务端点必须携带 token，尚未完成全资源授权。

查看状态或停止基础设施（保留数据）：

```powershell
. ./scripts/DevEnvironment.ps1
Initialize-DevEnvironment
docker compose -f compose.dev.yml ps
docker compose -f compose.dev.yml stop
```

不要执行带删除 volume 的清理命令，不批量导入旧 `sql/`。完整边界见 `dev/README.md`。

可覆盖的主要变量 / Spring 配置：

```text
DB_URL
SPRING_DATASOURCE_USERNAME
SPRING_DATASOURCE_PASSWORD
REDIS_HOST / REDIS_PORT
SPRING_DATA_REDIS_PASSWORD
RABBITMQ_HOST / RABBITMQ_PORT
SPRING_RABBITMQ_USERNAME / SPRING_RABBITMQ_PASSWORD
SPRING_DATA_MONGODB_URI
NACOS_SERVER_ADDR
SERVER_PORT
VITE_API_BASE_URL
VITE_API_PROXY_TARGET
```

`VITE_API_PROXY_TARGET` 当前默认 `http://127.0.0.1:8085`。数据库密码和 API 密钥不要在聊天中明文提供，放入本机忽略文件即可。

## 6. 浏览器验证

使用 `frontend-testing-debugging` 技能。Browser plugin not available，采用已安装的 Playwright 1.62.1 / Chromium，没有安装新浏览器依赖。入口 `http://127.0.0.1:3000/#/login`，标题 `Storytelling App`，桌面 1440×900、手机 390×844。

本轮流程：真实验证码 → 填写本地管理员登录 → 服务器菜单进入客户页 → 新增必填校验 → 新增 / 名称和类型筛选 → 详情 / 修改 → 状态切换并刷新验证 → 取消 / 确认删除 → UI 退出 → 旧 token HTTP 401。验证码答案来自该次 API 在本地 Redis 生成的真实值，不注入或模拟登录。

| 检查 | 结果 |
| --- | --- |
| 页面身份、非白屏、实际验证码图像 | 通过 |
| Vite 错误遮罩、JavaScript 异常 | 0 |
| 浏览器 console error / warning、失败请求 | 0 |
| 客户名称、编码、类型、联系人与 ID 契约 | 真实 UI 和 MySQL 核对通过 |
| 11 条真实客户分页、跨页去重、筛选回第一页 | 通过；测试数据随后清理 |
| 正常 / 停用状态筛选 | 通过；使用真实数字枚举 |
| 详情、修改、状态刷新保留、删除确认 / 取消 | 通过，最终删除状态直接查询 Docker MySQL |
| 服务器菜单、真实用户名、退出注销 | 通过，退出后的旧 token HTTP 401 |
| 桌面 / 手机客户页面及新增弹窗 | 已检查；手机文档宽度与 viewport 同为 390 |

表格横向滚动是预期行为，小屏不固定操作列，避免遮住数据；小屏顶栏只保留当前页面面包屑。截图和非敏感结果放在仓库外（见第 7 节）。客户统计 / 跟进、其他 ERP 页面、资源级授权及 token 自然过期仍未验收。未知路由回退保留前轮通过证据，本轮不扩大结论。

## 7. 日志与证据

主要日志位于本机 `$env:TEMP`：

```text
storytelling-admin-reactor-build.log
storytelling-admin-startup.log
storytelling-core-tests-final.log
storytelling-startup-regression-tests.log
storytelling-admin-tests-final.log
storytelling-other-build-final.log
storytelling-gateway-build.log
storytelling-ui-build-final.log
storytelling-workflow-continue-build.log
storytelling-workflow-continue-tests.log
storytelling-reactor-continue-build.log
storytelling-reactor-continue-clean-build.log
storytelling-docker-start.log
storytelling-docker-all-tests.log
storytelling-docker-reactor-compile.log
storytelling-ui-docker-build.log
storytelling-ui-docker-dev.log
```

示例：

```powershell
Select-String -LiteralPath .local/admin.stdout.log -Pattern 'Started WebApplication|Application run failed'
Select-String -LiteralPath "$env:TEMP/storytelling-docker-all-tests.log" -Pattern 'Tests run:|BUILD FAILURE'
```

各模块测试明细在 `target/surefire-reports/`。当前 admin stdout / stderr 和 PID 位于 `.local/`，后端非敏感验收结果为 `.local/dev-smoke-result.json`。不要直接粘贴整份 Spring 日志或 compose config，可能含开发口令或环境值。

仓库整体 `git diff --check` 仍报告前轮性能模块空白及 application.yml 末尾空行，本轮未顺带改写这些无关变更；本轮修改文件的独立空白检查通过。

浏览器脚本、JSON 和截图在仓库外：

```text
C:/Users/chen/.codex/visualizations/2026/12/05/01a2467e-51a6-7fa3-8f99-6dd6d35ac250/
  startup-qa.cjs
  startup-qa.json
  login-desktop.png
  login-mobile.png
```

复查命令：

```powershell
node 'C:/Users/chen/.codex/visualizations/2026/12/05/01a2467e-51a6-7fa3-8f99-6dd6d35ac250/startup-qa.cjs'
```

本轮真实 Docker / UI 验收资料：

```text
C:/Users/chen/.codex/visualizations/2026/12/06/01a24976-e7e7-7281-a34d-445a5ecdadec/
  docker-ui-qa.cjs
  docker-ui-qa.json
  docker-login-desktop.png
  docker-login-mobile.png
  docker-customers-desktop.png
  docker-customers-mobile.png
```

`docker-ui-qa.cjs` 读取本地凭据但不打印，使用真实 UI / HTTP / Docker SQL，清理所创建的客户并注销 token。复查前确保 UI / admin 已运行，运行脚本即可。

## 8. 完整可用的验收清单

2026-12-29 在本机 Windows + Docker 复验。`Run-All.ps1 -Offline`（`20261229-233324-ec66d5`）通过 17/17 个阶段，独立执行 `Test-All.ps1` 通过 13/13 个阶段。两次各通过 203 项检查，其中 Browser 按一项计，包含 19 项浏览器操作和布局断言。完整运行留存 40 张截图，浏览器未报告错误或警告。根 Maven 15 个构建条目通过；210 项测试中 209 通过、0 失败、0 错误、1 项外部 AI 调用跳过。

- [x] 根 Maven `clean verify`，含 common 15、service 35（跳过 1）、商城 API 2、admin 127、workflow 31。
- [x] `npm ci` 和前端生产构建；浏览器登录页和 9 个业务页面覆盖 1440×900、1366×768、390×844。大包体和 Sass 旧接口仍有构建警告。
- [x] `storytelling-acceptance` 专属 Compose：MySQL、Redis、MongoDB、RabbitMQ 健康；两库共 12 个版本，重跑校验一致。保留管理端直连配置。
- [x] 六个应用和 UI 联调。通过直接地址、Gateway、Vite 代理分别核对服务，验证 CORS、验证码、错误与重放、登录、当前用户、菜单和退出失效。
- [x] 管理端全部回归及会议 HTTP、WebSocket、浏览器两端 WebRTC 轨道、聊天、重连、持久化和关房。会议使用虚拟采集设备。
- [x] 短会话自然过期后 Admin 和 System 均拒绝；匿名与无效会话拒绝、非管理员菜单、资源归属、自身数据范围、角色变更与禁用生效。
- [x] 系统用户和角色增删改查，菜单、部门、岗位授权回读，重置密码。ERP 客户、商品、供应商增删改查和状态，客户统计、跟进入库。
- [x] 库存入库、出库、调拨、盘点、调整、预警、幂等、失败回滚、并发扣减和流水一致。100 请求从 50 件扣减，50 成功、50 库存不足，A 仓 0、B 仓 30。
- [x] 独立 Workflow 在专属 MySQL 启动。真实部署、发起、挂起/恢复、驳回、修订、委派、转办、两级审批、历史、流程图与重启恢复；参与人授权。
- [x] 商城核心 API 两个买家验收，含 SKU 默认项与批量回滚、收藏、已购评价、审核、并发重复点赞及取消。MySQL 关系与计数一致。
- [x] 报表模板和真实客户、商品、库存查询；下载 XLSX、CSV、PDF 并核对内容、计数和权限，浏览器可下载 XLSX。

验收边界是以上本地场景。生产数据迁移、支付、外部短信及 AI、跨公网会议、未聚合服务和采购销售订单页面均不计入通过范围。原 `storytelling-dev` 数据卷本轮未启用，直连 HTTP 在隔离端口验证。
