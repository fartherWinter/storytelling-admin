# Chronos 4.0 · 综合 ERP 实施与验收规格

**使用范围**：一家公司、一套人民币账、多部门、多仓、离散制造。入口沿用现有后台，左侧可按业务组或页面名筛选。原有采购、销售、补货、调拨、商城和报表继续使用同一套主数据和订单编号。商城 SKU 和 ERP 库存仍按映射对账，商城发货不会自动再扣一笔 ERP 库存。

## GitHub 功能对照

- [ERPNext](https://github.com/frappe/erpnext) 把采购、销售、会计、制造、质量和项目放在同一业务系统中。本版用同一商品、订单行、库存业务号和财务来源编号连接这些环节。工单有领料、报工、入库和报废记录，财务可以按来源重算和核对。
- [Odoo](https://github.com/odoo/odoo) 将 CRM、销售、仓库、制造、采购和项目分别组织为业务应用。本版沿用现有 Vue 与 Java 架构，各域在自己的路由文件声明页面，系统按登录角色合并菜单；日常操作可直接从工作台或单据进入。

对照用于确定功能与操作顺序，并不表示与上游数据库或插件兼容。以下均为本仓库的接口与行为。

## 先选环境

| 操作 | 业务环境 | 验收环境 |
|---|---|---|
| 首次启动或升级 | `pwsh -NoProfile -File ./scripts/Start-All.ps1 -Mode Business` | `pwsh -NoProfile -File ./scripts/Run-All.ps1` |
| 登录 | [15000](http://127.0.0.1:15000/#/login) | [13000](http://127.0.0.1:13000/#/login) |
| 管理员 | `admin`，初始密码在 `.local/business/credentials.json` 的 `AdminPassword` | `admin`，见 `.local/acceptance/credentials.json`，另有[验收岗位](ACCEPTANCE.md) |
| 状态、停止 | `Get-Status.ps1`、`Stop-All.ps1` 均传 `-Mode Business` | 同名脚本，省略 `-Mode` |
| 数据 | `storytelling-business` 独立 Compose 项目、端口、文件、凭据和前端构建目录 | `storytelling-acceptance` 独立 Compose 项目，示例商品、买家、本地短信收件箱与模拟支付只用于验收 |

依赖已缓存时启动命令可加 `-Offline`。两套服务可同时运行，构建时共用 Maven 的 `target`，请顺序启动。停止服务保留数据；升级前备份业务库、工作流库和文件目录。脚本核验已执行的 SQL 校验值，仅追加迁移。新业务环境为 V008、V021 选用 [无演示数据的迁移](../dev/business)，跳过 V022，正常创建默认仓 A、B、基础角色、科目和报表模板。未把验收数据拷入业务库。`Run-All` 拒绝在业务环境执行验收用例。

第一次使用：管理员先分配制单、审核、库管和财务岗位，准备客户、供应商、商品、仓库和员工档案；核实开账时点的实际库存、往来、资金及权益后，按[期初说明](ERP_ACCOUNTING.md)启用账套。原有业务可以在开账前运转，启用时按当时余额切入，不能把已确认的历史单据再制一次凭证。需要同一份数据中复核的单据，务必交给不同账号操作。

## P17–P36 交付表

菜单列为 `/#/` 后的地址。接口列为网关 `/api/erp/` 后的相对路径；数据列省略 `erp_` 前缀。新增主库结构和角色分别见 [V023](../dev/database/V023__business.sql)、[V024](../dev/database/V024__commercial.sql)、[V025](../dev/database/V025__accounting.sql)、[V026](../dev/database/V026__operations.sql)、[V027](../dev/database/V027__desk_roles.sql)、[V028](../dev/database/V028__work_cost.sql)、[V029](../dev/database/V029__employee_advances.sql)。

| 阶段 | 菜单与操作 | 主要接口 | 关键数据 | 如何验收 |
|---|---|---|---|---|
| P17 工作台 | `dashboard/index`、`desk/inbox`，岗位待办、单据、常用菜单、消息、操作记录 | `workbench/{overview,queues,favorites,audit}`、`search`、`notifications` | `user_preference`、`notification`、`document_link`、`operation_audit` | 复合角色合并队列，发运通知送达原制单人，按业务号搜回订单，各人消息独立 |
| P18 客户经营 | `crm/leads`，公海、跟进、商机、联系人 | `crm/leads/{id}/{action}`、`crm/opportunities` | `crm_lead`、`crm_contact`、`crm_activity` | 电话去重、转移、逾期提醒、关联已有客户 |
| P19 销售 | `crm/quotations`、`trade/contracts`，价目、签约、分批转单 | `crm/{prices,quotations}`、`trade/{contracts,credit}` | `customer_price`、`quotation`、`sale_contract`、`sale_release`、`collection_plan`、`customer_credit` | 100 件由 50 改为 48 元，仅最新版可签；60+40 转单，超量或超信用拒绝 |
| P20 采购 | `procurement/rfqs`、`procurement/performance`，比价、定标、合同与履约 | `procurement/rfqs`、`procurement/performance` | `rfq`、`rfq_bid`、`rfq_award`、`purchase_request` | 70+30 合询，三家报价，两份采购草稿总额 988 元 |
| P21 仓储 | `wms/locations`、`wms/lots`，库区库位、批次、序列号、盘点、移位 | `wms/{warehouses,zones,locations,lots,serials,putaways,issues,relocations,stocktakes,trace}` | `warehouse_zone`、`warehouse_location`、`stock_lot`、`stock_detail`、`stock_trace`、`stock_instruction` | 后到先过期的 60 件优先出库，再从另一批出 10，剩余 30 |
| P22 履约 | `wms/picking`、`wms/shipments`，预留、波次、复核、运单、签收 | `wms/{reservations,pick-lists,shipments}` | `stock_reservation`、`pick_list`、`shipment`、`trade_movement` | 实存 10、订单 8、预留 6，七日净需 2；发 4 再关闭，剩 6 可用；重复发运不多扣 |
| P23 账套与成本 | `accounting/book`、`accounting/cost`，期初、科目、成本中心、移动加权 | `accounting/{settings,openings,accounts,centers,costs,sync}` | `fin_book`、`fin_period`、`fin_account`、`fin_stock`、`fin_cost`、`fin_source` | 期初差额须为零；收 10 发 6 剩 4，预留不影响成本，重放不重复 |
| P24 资金 | `accounting/cash`、`accounting/bank`，跨单核销、预收付和对账 | `accounting/{funds,allocations,bank}` | `fin_cash`、`fin_allocation`、`fin_bank` | 实收 1,200 核销 600 和 400，保留预收 200；银行流水唯一匹配 |
| P25 发票 | `accounting/invoices`，含税金额、税率、原票红冲 | `accounting/invoices` | `fin_invoice`、`trade_order` | 超净履约额拒绝；按原税率红冲，尾笔清零 |
| P26 总账 | `accounting/vouchers`、`accounting/ledger`，手工制证、独立复核、过账、冲销 | `accounting/{vouchers,lines,statements}` | `fin_voucher`、`fin_line`、`fin_request` | 不平衡凭证及自审拒绝，已过账凭证可查明细 |
| P27 预算与资产 | `accounting/budgets`、`accounting/assets`，占用、执行、释放、购置与折旧 | `accounting/{budgets,fixed-assets}` | `fin_budget`、`fin_commitment`、`fin_budget_log`、`fin_asset`、`fin_asset_log` | 额度 1,000 占 600 后再占 401 被拒；1,200 元零残值 12 期，次月折旧 100 且不重复 |
| P28 结账与三表 | `accounting/periods`、`accounting/statements`，检查、结转、按科目穿透和 CSV | `accounting/periods/{checks,close}`、`accounting/statements` | `fin_period`、`fin_line`、`fin_voucher` | 示例资产 1,070＝负债 40＋权益 1,030，利润 30，净现金流 10；结转后开启下月 |
| P29 组织人事 | `people/employees`，岗位、技能、日历、调岗、离职 | `people/employees` | `ops_employee`、`ops_workday`、`sys_dept`（原名） | 验证转岗和指定工作日，未结事项拦截离职 |
| P30 工艺与计划 | `mfg/engineering`、`mfg/plans`，多级 BOM、路线、MRP、采购和子计划 | `mfg/{centers,boms,mrp,work-orders}` | `ops_center`、`ops_bom`、`ops_part`、`ops_route`、`ops_need` | 成品 10 件展开为 A20+B10，抵扣后 A 缺 4，循环 BOM 被拒 |
| P31 生产与成本 | `mfg/jobs`，领补退料、派工、工序报工 | `mfg/work-orders/{issue,extra,return,dispatch,report}` | `ops_job`、`ops_stock`、`ops_report`、`fin_cost` | 净材料 180＋人工 60，投产 10、合格 9 入库 216，报废 1 结损 24，在制清零 |
| P32 质量 | `qms/inspections`，来料、过程、完工与处置追溯 | `qms/inspections/{decide,rework,scrap}` | `ops_inspection`、`ops_disposition` | 来料待检不能普通收货，合格 9 件入库，隔离 1 件不得销售，重复决定不多入 |
| P33 设备 | `maintenance/devices`，设备绑定资产、维修、备件与复机 | `maintenance/equipment`、`maintenance/tickets/{start,part,complete}` | `ops_device`、`ops_repair`、`fin_asset` | 停机禁止派工，复机统计 60 分钟并更新下次保养 |
| P34 项目 | `projects/portfolio`，关联销售、前置任务、甘特图、风险、交付与毛利 | `projects`、`projects/tasks`、`projects/deliver` | `ops_project`、`ops_task`、`ops_job` | 未完成前置事项不可交付；收入 500－材料 180－人工 60－费用 30＝230 |
| P35 工时费用 | `projects/charges`，工时、预借、付款、报销、退补和核销 | `projects/{advances,charges}` | `ops_advance`、`ops_charge`、`fin_commitment` | 工时不能重叠，禁止自审；预借 500、实报 420，退 80 后核销 |
| P36 经营推演 | `insights/business`，7、30、90 天快照、比较与复盘 | `insights/{overview,profitability,cash-forecast}`、`scenarios/business` | `business_scenario` | 基线与压力同源，实际发货后复算结果不漂移，复盘可看到新发货 |

完整操作和请求说明：[客户、销售和采购](ERP_COMMERCIAL.md) · [财务](ERP_ACCOUNTING.md) · [制造、质量与项目](ERP_OPERATIONS.md)。
## 工作台、仓储和推演的请求约定

所有接口使用后台会话，路径前加 `/api/erp`。页面显隐由后端菜单和登录权限共同决定。不同账号的缓存与收藏分离，前端刷新权限时按新权限重新筛选。`GET /workbench/queues` 与 `/workbench/overview` 按授权返回未读、预留、质检、生产、维修和费用待办数。`GET /search?keyword=…&mine=true` 查本人采销单与调拨申请；去掉本人条件可按采销权限查单号、往来单位、关联库存业务号，调拨始终限定本人。`GET /notifications` 查最近 100 条，`POST /notifications/{id}/read` 仅操作自己的消息。`GET/POST /workbench/favorites` 读写菜单路径数组；`GET /workbench/audit` 查看个人最近 100 条成功的 ERP 非 GET 请求路径，不保存请求内容。该列表是操作记录，不是不可篡改的审计档案。

仓储写入由库管操作，管理者只读。库存作业使用每次操作独立的 UUID，超时重发时保留原请求和编号。数量都是整数，序列号每次一件；空库位使用 `0`。入库批号在同一商品内唯一，批号复用时效期必须一致。历史结存迁为 `OPENING`，后续未指定批号的普通入库归到 `DEFAULT`。库存实存＝可用＋锁定，批次明细汇总对应实存；预留只锁商品与仓库，不指定批次。调拨保留批号和序列号，目标进入默认库位。

| 路径 | 方法与参数 |
|---|---|
| `/wms/warehouses`、`/wms/zones`、`/wms/locations` | GET 返回仓库树所需的三组数据；POST 仓库 `{code,name}`、库区 `{parentId:仓库ID,name}`、库位 `{parentId:库区ID,code}` |
| `/wms/lots`、`/wms/serials`、`/wms/barcodes`、`/wms/expiry-alerts` | GET `keyword,page`，每页 50 条和至多 1 条下一页标记；效期预警包含已过期与未来 30 天。`GET /wms/trace/{code}` 支持商品编码、批号、序列号、订单号和库存业务号 |
| `/wms/putaways`、`/wms/issues` | POST `{id,productId,warehouseId,locationId,batchNo,serialNo,quantity,expiryDate,strategy}`；入库填批号，出库可留空按 `FEFO` 临期优先或 `FIFO` 批次创建时间优先 |
| `/wms/relocations`、`/wms/stocktakes` | POST 移位填 `detailId` 与目标 `locationId`，不改变仓库实存；盘点填该商品全仓实盘数，不接受指定批号、库位或序列号，不能低于预留 |
| `/wms/reservations` | GET `keyword` 查订单及作业；POST `{id,orderId,lineId,quantity}`，`POST /wms/reservations/{id}/release` 释放余数；旧发货入口优先消耗已有预留 |
| `/wms/pick-lists`、`/wms/shipments` | POST 拣货 `{id,reservationId,wave}`；`/{id}/confirm` 提交 `{value:商品编码}`；POST 发运 `{id,pickId,carrier,trackingNo}`；`/{id}/sign` 提交 `{value:签收人}`。运单重复提交只记一笔原单履约 |

### 推演如何读数

管理者或管理员可 `GET /insights/overview?horizon=30` 查看实时基线，`profitability` 与 `cash-forecast` 复用同一结果。`POST /scenarios/business` 示例：

```json
{"id":"39531fb9-27c4-4611-bfd5-04a1af99072b","name":"旺季备货","horizon":30,"parameters":{"demandPct":20,"pricePct":10,"supplyDays":2,"rejectPct":5,"collectionDays":7}}
```

`GET /scenarios/business` 返回本人最近 100 次推演；在其后追加 `/{id}/compare` 查双情景结果、`/{id}/review` 查截至当前或期末的实际净发货额和已过账现金、`POST /{id}/run` 解冻原始输入复算。快照含基准日、分仓可用量、已审未履约订单行及其预留、已履约未结款、未完工用料和预计产出。只保存推演本身，不自动建采购单、扣库存或生成凭证。

按日先收货、再分配生产用料、计入可完成产量、最后满足当日销售。已锁数量只给原销售行使用；销售需求变化按整件向上取整，生产不良率向下折算合格件。价格变化用于未来采购支出与销售估算成本，既有未结款不重定价。到期日早于交付日则按交付日收付。现金起点只用已过账资金科目，未开账显示“未开账”。缺料按到期当日累计，风险单号去重，缺口不自动延期再排；该模型不做有限产能排程、日内多层工序调度或自动融资。毛利估算不能替代已结账财务报表。
## 回归与边界

从仓库根目录执行 `pwsh -NoProfile -File ./scripts/Run-All.ps1 -Offline`，默认包含原业务和以下专项。在已有、已升级的验收栈可单独运行：

```powershell
pwsh -NoProfile -File ./scripts/Test-All.ps1 -Module 'Commercial,Warehouse,Operations,Accounting,ErpBrowser'
```

- [Commercial](../scripts/acceptance/Commercial.ps1)、[Warehouse](../scripts/acceptance/Warehouse.ps1) 和 [Operations](../scripts/acceptance/Operations.ps1) 使用真实网关与不同岗位。测试对象按本轮编号清理，保留流程历史及操作记录。
- [Accounting](../scripts/acceptance/Accounting.ps1) 在独立临时 MySQL 库验证服务、过账、折旧和报表，无需启用正在使用的账套。独立调用该脚本时可指定 `-Environment acceptance`；要求已经生成 Maven 测试类路径。
- [ErpBrowser](../storytelling-ui/tests/erp-pages.mjs) 从路由目录读取新增 30 页，用管理员表单登录，检查菜单、跳转、接口响应、渲染、横向溢出和控制台，按 1440×900、1366×768、390×844 保存截图。登录与交易操作另由原 Browser 覆盖；新页冒烟不等于逐项点击所有按钮。
- 全量结果见 `.local/acceptance/runs/<运行编号>/reports/summary.html`，浏览器详情 `browser-results.json` 与 `erp-browser-results.json`，同级 `screenshots/` 存截图。长账本、故障恢复、线程实验需显式选择。

业务范围为本机完整流程及内部核算。对接真实支付、短信、银行、物流和税务平台，发薪、跨公司合并、多币种及有限产能优化均在本版范围外。采购待检是先登记待检数量再控制放行，未登记的普通收货仍走原入口；报价和合同以单一商品和发货仓为单位。制造现场成本使用登记时价格，账务成本请看同步后的财务明细。
