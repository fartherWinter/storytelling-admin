# 本地六应用架构

[综合 ERP](ERP_4.md) 沿用下图六个服务。Business 默认整组端口加 2000，前端使用生产构建的本机预览，后端启用 `business`，不加载演示数据、验收短会话或模拟支付。Admin 对商品、仓库、订单与批次共用本地事务；资金、凭证与制造成本按来源编号去重，业务单据与总账通过成本同步衔接。主库与工作流库仍由各自的服务维护。

验收环境把同一业务的主入口固定到一个服务。Vue 页面发送同源 `/api` 请求，由 Vite 转发到 Spring Cloud Gateway，路由由 [application-acceptance.yml](../gateway/src/main/resources/application-acceptance.yml) 定义。使用回环地址，不依赖外部 Nacos。

```mermaid
flowchart LR
  UI[Vue :13000] -->|HTTP / WS| GW[Gateway :18100]
  GW -->|sys / erp / conference| A[Admin :18085]
  GW -->|system| S[System :18081]
  GW -->|workflow| W[Workflow :18083]
  GW -->|mall| M[API :18086]
  GW -->|report/api| R[Report :18084]
  S --> DB[(storytelling)]
  A --> DB
  M --> DB
  R --> DB
  W --> WF[(storytelling_workflow)]
  A --> REDIS[(隔离 Redis)]
  S --> REDIS
  M --> REDIS
  W -.身份.-> A
  A -->|冻结方案、确认审批| W
  A -->|Outbox| MQ[RabbitMQ]
  MQ -->|库存事件 ID| R
  R -.身份.-> A
  M -.后台身份.-> A
  R --> Files[本地文件]
```

- **Admin、System**：共享 Sa-Token 会话、账号与角色。Admin 负责验证码、登录、菜单、ERP 和会议信令；System 负责用户及角色维护。账号状态、角色授权与数据范围由服务端重新检查。菜单和按钮用于引导，不能替代资源校验。
- **会议**：HTTP 授权入会，WebSocket 使用短时票据，房间和聊天记录持久化。浏览器间 WebRTC 传输音视频；验收验证同机两端，不代表跨公网 NAT 环境。
- **Workflow**：独立 Flowable 服务使用专库；工作流控制器按发起人、参与人、当前经办人和管理员操作分权。重启测试同时比对任务、表单 ID、历史版本与审批进度。
- **经营时间机**：Admin 在同一事务写库存余额、流水、版本事件与 Outbox。Workflow 读取并保存申请人的冻结快照，独立审批。申请人执行时 Admin 先读取审批结果，再在本地锁定计划与商品、比对版本并记账。详见[决策流程](CHRONOS.md)。
- **商城 API**：`mall-core` 按需加载商品、SKU、订单、收藏和评价模块。后台管理身份与买家分离；仅 `acceptance` 加 `mall-core` 启用本地短信投递。商城商品与 ERP 商品是两套数据。
- **采销与往来**：Admin 保存单据版本，Workflow 单独审核。分批收发与退货在同一事务中记库存流水和往来发生额；收付与退款仅核销，不重复记库存。见[采销说明](TRADE.md)。
- **分账协同**：补货只读映射有效期和商城实付历史，用户确认后带入需求。未来采销采用已审核未收发的余量，单据执行和商城发货分别使用 ERP 与商城库存；退款另记。见[补货](PLANNING.md)与[商城运营](MALL_OPERATIONS.md)。
- **Report**：报表模板选择预定义客户、商品、库存、采销、履约、账龄和周转查询，筛选值绑定为参数。生成记录与本地文件对应，下载时检查所有权、状态、有效期和文件位置。

[原直连模式](../dev/README.md) 使用 UI 3000、Admin 8085、独立 Compose 项目 `storytelling-dev`。如果未开启 `VITE_FULL_STACK`，Vite 沿用原直连代理。服务接口详见[契约](API_CONTRACT.md)，迁移和数据归属详见[数据库](DATABASE.md)。
