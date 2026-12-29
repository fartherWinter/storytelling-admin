# Storytelling 项目导览

第一次接手，建议从 **管理员登录 → ERP → 客户管理** 开始。这个流程覆盖验证码、登录、菜单、分页、增删改查和退出，也是仓库提供数据库迁移与联调脚本的业务主线。商城、工作流、报表等模块的完成度不同，不能从页面数量判断可用范围。

## 六应用联调（推荐）

在 Windows + Docker 下，执行 `pwsh -NoProfile -File ./scripts/Run-All.ps1`。从[管理端](http://127.0.0.1:13000/#/login)登录后，选择客户、商品、供应商、库存、系统用户与角色、会议、审批和报表页面。商城在本轮通过 API 验收。账号、端口、报告及停止命令见[验收手册](docs/ACCEPTANCE.md)。

## 仅开发管理端（保留的直连模式）

准备 PowerShell 7、JDK（项目编译目标为 17）、Maven、Docker Compose 和 Node.js/npm。从仓库根目录打开两个终端：

```powershell
# 终端 1：启动基础设施、执行开发迁移、打包并启动管理端
./scripts/Start-Dev.ps1
# 管理端启动成功后，可执行真实后端冒烟检查
./scripts/Test-Dev.ps1
```

```powershell
# 终端 2：首次安装依赖并启动前端
Set-Location storytelling-ui
npm ci
npm run dev -- --host 127.0.0.1 --port 3000 --strictPort
```

打开 [本地登录页](http://127.0.0.1:3000/#/login)。初始账号为 `admin`，密码见本机 `.local/dev-credentials.json` 的 `AdminPassword`。启动日志在 `.local/admin.stdout.log`。重启、停止基础设施及数据保留方式见 [本地开发说明](dev/README.md)。

```mermaid
flowchart LR
    UI["Vue 管理后台 :3000"] -->|"/api/* 去掉 /api"| A["admin :8085"]
    A --> S["共享 service / DAO"]
    S --> DB["MySQL :13306"]
    A --> R["Redis :16379"]
    UI -.->|"/api/report/api/* 优先匹配"| RP["独立 report :8084，需另启"]
```

[启动脚本](scripts/Start-Dev.ps1) 还通过 [Compose](compose.dev.yml) 启动 MongoDB（27018）和 RabbitMQ（5672，管理端 15672）。默认关闭 Nacos 服务发现，登录和客户管理不经过网关，也不需要单独启动商城 API。

数据库以 [V001 系统基础表和菜单](dev/database/V001__system_baseline.sql) 、[V002 客户表](dev/database/V002__customer_baseline.sql) 和 [V004 跟进与基础资料](dev/database/V004__erp.sql) 为准。Flowable 自行管理引擎表。迁移脚本按文件名和校验值记录版本，扩展业务时应新增迁移。仓库没有 `sql/storytelling.sql`，不要批量导入旧 `sql/` 目录。

## 模块怎么分工

后端是 Spring Boot 3.2.12 多模块工程。管理端集中处理 ERP、系统管理、工作流、报表等业务，部分业务另有独立服务。定位代码时，先从前端请求和代理确认实际入口。

[根 POM](pom.xml) 聚合 11 个一级模块。加上根工程和 [security](storytelling-security/pom.xml) 下的 3 个子模块，Maven 共构建 15 个条目。其中 6 个应用有启动入口，表中端口为开发配置默认值：

| 应用 | 主类 | 端口 | 职责 |
| --- | --- | --- | --- |
| [storytelling-admin](storytelling-admin/src/main/java/com/chennian/storytelling/admin/WebApplication.java) | `WebApplication` | 8085 | 管理后台，包含登录、ERP、财务、制造、会议、内嵌工作流等 |
| [storytelling-api](storytelling-api/src/main/java/com/chennian/storytelling/api/StorytellingApplication.java) | `StorytellingApplication` | 8085 | 商城用户、商品、购物车、订单、支付和 AI 客服；与 admin 同启需调整端口 |
| [storytelling-system](storytelling-system/src/main/java/com/chennian/storytelling/system/SystemServiceApplication.java) | `SystemServiceApplication` | 8081 | 用户、角色、菜单、部门，与 admin 部分功能重叠 |
| [storytelling-workflow](storytelling-workflow/src/main/java/com/chennian/storytelling/workflow/WorkflowApplication.java) | `WorkflowApplication` | 8083 | 独立 Flowable 流程、表单、任务接口 |
| [storytelling-report](storytelling-report/src/main/java/com/chennian/storytelling/report/ReportCenterApplication.java) | `ReportCenterApplication` | 8084 | 独立报表模板、生成及下载，前缀 `/report/api` |
| [gateway](gateway/src/main/resources/application-dev.yml) | `GatewayApplication` | 8100 | Spring Cloud Gateway；开发配置显式转发 `/sys`、`/app`、`/common`、`/excel`，不含 `/erp` |

其余 5 个一级模块是共享层：`storytelling-service` 实现业务逻辑，`storytelling-dao` 提供 Mapper 和 SQL 映射，`storytelling-bean` 定义实体和传输对象，`storytelling-common` 提供通用组件，`storytelling-security` 分公共、管理端和商城认证。`admin`、`api`、`system` 都依赖同一个 `service`，修改共享逻辑需要考虑三个入口。

`storytelling-product`、`storytelling-user`、`storytelling-inventory`、`storytelling-payment` 有各自的 POM，但不在根构建中。`storytelling-ui` 是独立的 [npm 工程](storytelling-ui/package.json)，使用 Vue 3、Vite、Element Plus、Pinia、Vue Router 和 Axios。

## 跟一次直连请求：从登录到客户分页

1. [登录页](storytelling-ui/src/views/ErpLogin.vue) 请求 `/sys/login/captchaImage` 和 `/sys/login/login`。[Axios 封装](storytelling-ui/src/utils/request.js) 默认添加 `/api` 前缀，登录后携带 `token` 请求头，普通 JSON 响应按业务码 `200` 判断成功。
2. [路由表](storytelling-ui/src/router/index.js) 注册本地页面，[侧栏](storytelling-ui/src/layout/index.vue) 则通过 [getRouters](storytelling-admin/src/main/java/com/chennian/storytelling/admin/controller/SysLoginController.java) 获取菜单。初始菜单只含 ERP → Customers。排查“页面存在但菜单不显示”时，先核对后端返回的菜单树和角色关联。
3. [客户页面](storytelling-ui/src/views/erp/CustomerManagement.vue) 调用 [erp.js](storytelling-ui/src/api/erp.js) 的 `getCustomerList`（即 `getCustomerPage`）。请求是 `POST /api/erp/customer/page`，分页字段 `current`、`size` 和筛选条件放在查询参数中。[Vite](storytelling-ui/vite.config.js) 去掉 `/api` 后转发到 `8085`。
4. [CustomerController.page](storytelling-admin/src/main/java/com/chennian/storytelling/admin/controller/CustomerController.java) 接收参数，[CustomerServiceImpl.findByPage](storytelling-service/src/main/java/com/chennian/storytelling/service/impl/CustomerServiceImpl.java) 按客户编码、名称、类型与状态筛选，按创建时间倒序。
5. MyBatis-Plus 通过 [CustomerMapper](storytelling-dao/src/main/java/com/chennian/storytelling/dao/CustomerMapper.java) 和 [Customer 实体](storytelling-bean/src/main/java/com/chennian/storytelling/bean/model/Customer.java) 访问 `erp_customer`。页面读取 `data.records` 和 `data.total`。修改字段时要同时核对表结构、实体和页面。

## 关键修复与边界

原基线 `e8a52eb` 的管理端测试有 10 个失败、2 个错误，集中在会议控制器。当前回归包含 MVC 契约、真实双用户会议和消息入库；客户统计及跟进直接查询 MySQL。独立工作流从 `storytelling_workflow` 取回历史、表单和审批状态，报表从 ERP 业务表取数。操作入口与服务责任见[架构图](docs/ARCHITECTURE.md)。

复验请看[当前清单](PROJECT_STARTUP_ISSUES.md#8-完整可用的验收清单)与本次运行的 `results.json`。验收不代表仓库中所有演示页、生产部署、外部支付/短信/AI 服务或四个未聚合 Maven 工程均可用。
