# 本地数据库与迁移

本项目有开发演示、集成验收和日常业务三套独立的本地数据。要跑系统管理、ERP、会议、审批、商城和报表的联调，请使用 **验收环境**。`Start-Dev.ps1` 只建 Admin 直连及客户跟进所需的基础表，不能用于全量验收。

| | 开发演示 | 集成验收 |
|---|---|---|
| 入口（在仓库根目录执行） | `pwsh -NoProfile -File ./scripts/Start-Dev.ps1` | `pwsh -NoProfile -File ./scripts/Run-All.ps1` |
| Compose 项目 | `storytelling-dev` | `storytelling-acceptance` |
| MySQL 8.4 | `127.0.0.1:13306` | `127.0.0.1:23306` |
| Redis / MongoDB | `16379` / `27018` | `26379` / `37018` |
| RabbitMQ / 管理端口 | `5672` / `15672` | `15673` / `25673` |
| 本地凭据文件 | `.local/dev-credentials.json` | `.local/acceptance/credentials.json` |
| 数据库 | `storytelling` | `storytelling` 和 `storytelling_workflow` |

[日常业务](ERP_4.md) 使用 `pwsh -NoProfile -File ./scripts/Start-All.ps1 -Mode Business`，创建 `storytelling-business` 项目及独立卷，默认端口比验收环境分别高 2000（MySQL 25306、Redis 28379、MongoDB 39018、RabbitMQ 17673）。文件位于 `.local/business/`。主库初始化时使用 `dev/business/` 内 V008、V021 的无样本版本、跳过 V022，不创建测试买家及示例业务账号。两套完整环境的同版本校验值可能不同，切勿互相覆盖。

三套环境复用 [compose.dev.yml](../compose.dev.yml)，项目名决定容器和持久卷的命名空间，即使数据库同名也不共用数据。端口均绑定回环地址。验收脚本的 `-PortOffset 100` 会给整组默认端口加 100；实际端口见 `.local/acceptance/environment.json`。偏移量不能用来创建第二套验收库。切换偏移前先停掉当前验收服务。不要把本地凭据或带认证信息的连接串写入报告。

## 初始化与升级

1. [Infrastructure.ps1](../scripts/acceptance/Infrastructure.ps1) 等待容器健康，并在验收 MySQL 内创建、授权 `storytelling_workflow`。业务库使用 `utf8mb4`，脚本通过 Compose 容器里的 MySQL 客户端执行 SQL。
2. [Update-DevDatabase](../scripts/DevEnvironment.ps1) 将 [dev/database](../dev/database) 中的 `V*.sql` 按文件名排序。验收执行所有版本，直连演示只执行 V001、V002 和 V004。`V007__*`、`V014__*`、`V018__*` 进入工作流库，其余进入主库。增加工作流版本时，必须同时调整该路由并验证在正确的库建表。
3. 两个库各有一份 `dev_schema_version(version, checksum, applied_at)`。`version` 是完整文件名，`checksum` 是原文件字节的 SHA-256。内容一致则跳过，已应用文件变动会停止迁移。把结构变更写在新的补零编号文件中，例如 `V013__example.sql`，不要修改旧版或覆盖校验值。
4. 单个脚本执行完成后才登记版本。MySQL DDL 可能已提交，失败时先检查具体报错、对象和版本记录，修正尚未登记的迁移后再运行。重复执行的建表和种子语句应允许对象已存在。启动工作流应用时，Flowable 在独立库维护自己的引擎表；这些表不逐个登记进脚本版本表。
5. [Database.ps1](../scripts/acceptance/Database.ps1) 在验收库补齐角色账号和两位测试买家，导出 `.local/acceptance/reports/migration-status.json`。管理员固定为 `sys_user.user_id=1`，现有管理员不会因重跑而重置密码。`buyerA`、`buyerB` 属于 `mall_user`，通过验收专用的本地短信投递流程登录。

检查是否漏迁时，分别在两个库执行以下只读查询，或直接查看迁移报告。主库应包含 V001–V006、V008–V013、V015–V017、V019、V021–V029（业务库不含 V022），工作流库包含 V007、V014、V018。

```sql
SELECT DATABASE() AS db, version, checksum, applied_at
FROM dev_schema_version ORDER BY version;
```

## 版本与数据归属

| 版本 | 表与用途 |
|---|---|
| V001 | `sys_dept`、`sys_user`、`sys_role`、`sys_menu`、`sys_post` 和 `sys_user_role`、`sys_user_post`、`sys_role_menu`、`sys_role_dept`；建立基础部门、管理员角色及 ERP 导航。 |
| V002 | `erp_customer` 客户档案。 |
| V003 | `sys_permission`、`sys_role_permission` 和默认岗位关系。业务菜单和操作权限还依赖 V011、V012。 |
| V004 | `erp_customer_followup`、`erp_product_category`、`erp_product`、`erp_supplier`。删除客户级联删除跟进；商品按分类外键关联，采购价和售价非负，上限必须高于下限。 |
| V005 | `erp_warehouse`（预置 A 仓、B 仓）、`erp_inventory` 库存余额、`erp_inventory_operation` 业务编号及请求、`erp_inventory_log` 流水。 |
| V006 | `conference_room` 存房主、状态、密码摘要和房间信息；`conference_message` 按房间和消息序号存聊天内容。连接句柄与实时媒体不入库。 |
| V007 | **工作流库**：`wf_document` 存文档，`wf_form_revision` 存提交版本，`wf_approval` 关联实例、申请人和表单，`wf_approval_action` 记录操作。引擎任务、历史等由 Flowable 管理。 |
| V008 | `mall_user`、`mall_category`、`mall_product`、`mall_product_sku`；预置办公用品分类 `OFFICE` 和商品 `OFFICE-A5`。商城商品与 ERP 商品使用不同的 ID 和库存。 |
| V009 | `mall_product_favorite`、`mall_order`、`mall_sub_order`、`mall_product_review`、`mall_product_review_like`。订单及明细用于确认购买关系，验收脚本只创建本轮订单。 |
| V010 | `report_template` 存报表模板，`report_record` 存状态、路径、大小、下载计数和失败原因。二进制文件位于 `REPORT_STORAGE_PATH`，验收默认为 `.local/acceptance/files`，备份时需同时保留文件。 |
| V011 | 业务菜单、操作节点、`operator`、`keeper`、`approver`、`reader` 四个角色及授权关系。 |
| V012 | 拆分会议查看和创建权限，补齐系统操作及会议管理权限。业务员可以查看、加入会议，不能凭借菜单入口创建会议。 |
| V013 | `erp_inventory_event` 关联商品版本与原始流水；`erp_simulation`、`erp_simulation_branch`、`erp_transfer_plan` 保存模拟和调拨申请。`domain_event_outbox` 记录待投递事件，`report_inventory_fact` 按商品、版本、仓库唯一。初始条件为无存量库存，未回填旧流水。 |
| V014 | **工作流库**：`wf_transfer_approval` 关联唯一计划、审批快照、流程实例及审核结论。 |
| V015 | 固定场景起始日 `start_on`，已有场景按创建日期初始化。 |
| V016 | 财务、经营管理者、商城运营角色，调拨审批查询缓存；执行时仍读取审批原件。 |
| V017 | 采销单、采购需求、明细版本、业务与核销流水、库存关联、报表模板和授权。 |
| V018 | 工作流专库的采销审核，订单和版本标识一次独立审批。 |
| V019 | SKU 映射有效期、完整采集日，推演批次、压力、费用及来源记录。 |
| V021 | 商城履约事件、售后及评价、运营权限与 `DEMO-P16-` 专属示例。 |
| V022 | 对齐示例 SKU 的创建时间、单位与历史订单。Admin 启动时通过库存服务为样本建账，`DEMO-NB-015` 映射到 B 仓。 |
| V023 | 个人收藏、通知、操作记录、关联单据、仓储批次库位、预留发运和经营快照。已有实存回填至 `OPENING` 批次。 |
| V024 | 线索、报价、信用、销售合同、回款、询价和定标。 |
| V025 | 人民币账套、科目、库存成本、资金核销、银行、发票、凭证、预算和资产。未确认期初前 `opened_at` 为空。 |
| V026 | 员工、工作中心、设备、项目、物料清单、工艺、工单、检验、工时与费用。 |
| V027 | 向新增业务角色授予单据与消息菜单，并校正发运入口。 |
| V028 | 生产工时计提所需的应付职工薪酬科目。 |
| V029 | 员工借款及其与报销、核销的关联和 1221 科目。 |

## 业务一致性

库存按 `(product_id, warehouse_id)` 唯一。一次请求在同一个事务中占用 `business_no`、锁定商品和库存行、写入库存及流水。相同操作人重试相同请求返回已处理行数；换操作人、改内容或换操作复用同一编号会失败。调拨用一个业务编号写出入两条流水；整批盘点任一行失败，业务编号、前面各行和流水一起回滚。

商城按商品锁定 SKU 变更。生成列 `default_product_id` 的唯一索引保证每个商品至多有一个默认 SKU，应用为有启用项的商品选出默认项，商品库存取启用项总和、售价取默认项售价。收藏由 `(user_id, product_id)` 唯一约束；评价每个用户、订单和商品只允许一条；点赞以 `(review_id, user_id)` 为主键，在同一事务内维护 `like_count`。

以下只读核对在主库执行，正常均返回零行：

```sql
SELECT product_id, warehouse_id FROM erp_inventory
WHERE quantity <> available_quantity + locked_quantity
   OR available_quantity < 0 OR locked_quantity < 0;

SELECT document_number, product_id, warehouse_id FROM erp_inventory_log
WHERE before_quantity + change_quantity <> after_quantity;

-- 等待消息消费完成后，对照真实入账与报表投影。
SELECT e.product_id, e.revision, l.warehouse_id
FROM erp_inventory_event e
JOIN erp_inventory_log l ON l.document_number=e.business_no AND l.product_id=e.product_id
LEFT JOIN report_inventory_fact f ON f.product_id=e.product_id
    AND f.warehouse_id=l.warehouse_id AND f.revision=e.revision
WHERE f.revision IS NULL OR f.quantity<>l.after_quantity OR f.delta<>l.change_quantity;

SELECT product_id FROM mall_product_sku
GROUP BY product_id
HAVING SUM(is_default) <> IF(SUM(status = 1) > 0, 1, 0);

SELECT r.id, r.like_count, COUNT(l.user_id) AS actual_likes
FROM mall_product_review r
LEFT JOIN mall_product_review_like l ON l.review_id = r.id
GROUP BY r.id, r.like_count HAVING COUNT(l.user_id) <> r.like_count;
```

验收服务使用持久卷；重启应用不会自动清空历史。ERP、库存、商城等用本轮唯一标识清理临时数据，因此并发结果应以 `.local/acceptance/reports/inventory-concurrency.json` 和当次验收记录为准。审批检查会重启工作流服务核对任务、表单版本和操作历史。接口约定见 [API_CONTRACT.md](API_CONTRACT.md)。
