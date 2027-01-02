# Chronos 阶段交付与验收

## P41–P50 · 物料、排程、对账与复盘

[Chronos 4.2 连续长任务书](ROADMAP_P41_PLUS.md)中的 P41–P50 已在本地完成，未发布。从风险日能核对逐单分料、回当前计划确认补缺、按齐套和设备约束试排，再用实际放行、收发退货和已过账资金复盘。财务可按原单查库存与凭证来源。

**2026-12-31 最终联合验收 `20261231-123454-c391d9`**：`node storytelling-ui/tests/decisions.mjs` 通过；`pwsh -NoProfile -File ./scripts/Run-All.ps1 -Offline` 通过 22/22 阶段、348 项检查，默认模块无遗漏。Maven 243 项中 242 通过、0 失败、0 错误，跳过既有的 1 项 DeepSeek 外部实调。前端类型检查与生产构建通过。`Browser`、`ErpBrowser` 各有 31、42 条浏览器记录和 104、96 张截图；两份报告均为 0 错误、0 告警。P47 业务恢复已执行；本轮未改库存消息追平与长账本回放，未选独立 `Recovery`、`Ledger`，`Experiments` 不在本轮范围。

本机证据在 `.local/acceptance/runs/20261231-123454-c391d9/` 的 `reports/` 和 `screenshots/`。首轮自动通过后人工发现部分截图过早，手机核销金额、风险明细入口超出视口；`20261231-122824-35cf0c` 新断言复现，`20261231-123113-eaa75f` 修复后通过，最终全量已覆盖。复查 `alert-return-1366x768.png`、`account-return-390x844.png`、`business-risks-mobile-390x844.png`、`shortage-evidence-1440x900.png`、`joint-schedule-1440x900.png` 和 `execution-review-390x844.png` 可逐项核对。

[岗位操作与工单测量](ERP_42.md) · [逐项检查](EXECUTION_PLAN.md) · [只读查询](API_CONTRACT.md)。本机阶段验证：`20261231-114319-de8bba` 覆盖分料、筛选返回、跨岗位收发、异常恢复和缺料转单；`20261231-115431-e0d427` 增加联合试排及不写入检查；`20261231-120533-194b5e` 验证真实过账、截止与月结。历史阶段编号仅对应当时版本。

## P37–P40 · 经营风险与生产试排

[4.1 路线图、操作步骤与验收样例](ROADMAP_P37_PLUS.md)延续 P36 的经营快照和 P30 的生产计划。

**2026-12-31 联合验收 `20261231-095342-0e4681`**：`pwsh -NoProfile -File ./scripts/Run-All.ps1 -Offline` 通过 22/22 阶段、312 项检查。Java 测试 236 项通过，跳过 1 项 DeepSeek 外部实调。前端类型检查与生产构建通过。`Browser`、`ErpBrowser` 分别保存 98、93 张截图，两份报告均为 0 错误、0 告警。未选 `Recovery`、`Ledger`、`Experiments`。

本机证据在 `.local/acceptance/runs/20261231-095342-0e4681/`。`screenshots/business-review-1440x900.png` 显示首日新增缺料 9 件，`business-risks-mobile-390x844.png` 记录手机查单，`capacity-load-1440x900.png` 记录首日 480 分钟、次日 60 分钟。验收另核对 120% 产能下首日排完 540 分钟和试排后原工单不变。浏览器使用未开账环境；已开账现金差额、清单截断、90 天未排完等边界由 `node storytelling-ui/tests/decisions.mjs` 验证通过。

## P17–P36 · 综合 ERP 4.0

从[综合版规格](ERP_4.md)进入各阶段的菜单、接口、数据与验收表。业务环境使用 `Start-All.ps1 -Mode Business` 独立启动，默认 `Run-All.ps1` 只向验收环境写入测试样本。

| 阶段 | 使用路径 | 证据 |
|---|---|---|
| P17 | 我的工作台 → 单据与消息 | 复合权限、收藏、关联业务号、发运通知与本人操作 |
| P18–P20 | [商机 → 报价 → 合同；需求 → 询价 → 定标](ERP_COMMERCIAL.md) | `Commercial` 及原 `ERP` |
| P21–P22 | [仓库 → 预留 → 拣货 → 发运](ERP_4.md) | `Warehouse` 及原 `Inventory` |
| P23–P28 | [期初 → 成本 → 核销 → 凭证 → 月结 → 三表](ERP_ACCOUNTING.md) | `Accounting` 独立 MySQL 临时库 |
| P29–P35 | [员工、BOM、MRP、工单、质检、设备、项目、借款与报销](ERP_OPERATIONS.md) | `Operations` 和生产成本专项 |
| P36 | [经营推演](ERP_4.md) → 保存压力假设 → 快照复算 → 实际复盘 | `Warehouse`、`BusinessProjectionTest` |

**2026-12-30 联合验收 `20261230-220949-168ba7`**：`pwsh -NoProfile -File ./scripts/Run-All.ps1 -Offline` 通过 22/22 阶段、311 项检查。Java 测试 236 项通过、1 项外部 DeepSeek 实调跳过。前端类型检查与生产构建通过。原 17 页跨岗位回归保存 98 张截图，新增 30 页按三种视口检查保存 90 张截图；两份浏览器报告的错误和告警均为 0。未选 `Recovery`、`Ledger`、`Experiments` 三项耗时实验。

本机证据目录 `.local/acceptance/runs/20261230-220949-168ba7/`，总览见 `reports/summary.html`，详情见 `reports/results.json`、`reports/browser-results.json`、`reports/erp-browser-results.json`。`Accounting` 使用单独创建的临时 MySQL 库，不启用用户账套。

**业务环境**：`Start-All.ps1 -Mode Business -Offline` 启动记录 `20261230-220519-f1a325`，7/7 阶段。经 15000 端口实际登录并读取菜单、个人待办、仓储、财务、制造、推演和 CRM。复核业务库 1 个管理员，商品、进销存订单、商城订单、财务凭证及工单均为 0。

## P13–P16 · 历史交付

**2026-12-30：P13–P16 分阶段交付。** 当前范围见[执行计划](EXECUTION_PLAN.md)，操作步骤见[经营时间机](CHRONOS.md)，基准数据和取舍见[实验记录](EXPERIMENTS.md)。

| 阶段 | 独立入口 | 验收路径 |
|---|---|---|
| P13 工作台 | `/#/dashboard/index` | 用不同角色登录；库管选预警仓位，核对各仓可用量，手机返回保持筛选 |
| P14 进销存 | `/#/trade/purchases`、`/#/trade/sales`、`/#/trade/settlements` | [新建至部分核销、退货冲抵](TRADE.md)，无需商城订单 |
| P15 补货 | `/#/erp/planning` | [手填或导入实付、比较压力和费用、逐商品执行](PLANNING.md)，不要求存在采销订单 |
| P16 商城 | `/#/mall/operations` | [示例订单、运单、验收、补发或退款登记](MALL_OPERATIONS.md)，映射只用于对账与分析 |

**P13–P16 联合验收 `20261230-210840-7ad284`：** `pwsh -NoProfile -File ./scripts/Run-All.ps1 -Offline` 通过 17/17 阶段、286 项检查。Java 测试 220 项通过，1 项外部调用跳过；前端类型检查和生产构建通过。浏览器使用 8 个后台账号，覆盖 17 个页面、3 种视口，保存 98 张截图，控制台无错误或告警。本轮未选长账本、恢复和线程实验。

本机结果在 `.local/acceptance/runs/20261230-210840-7ad284/`。打开 `reports/summary.html` 查看各阶段；`screenshots/` 下的 `workbench`、`stock-detail`、`trade-mobile-lines`、`trade-reconciliation`、`planning-comparison` 和 `mall-order` 分别记录预警、手机查库与审单、往来、补货推演和商城订单。

下面 P7–P12 记录各首版的范围。P15 新增在线实付读取和来源存档，P16 增加独立售后记录。

**联合验收 `20261230-172750-fffdae`：** 运行 `pwsh -NoProfile -File ./scripts/Run-All.ps1 -Offline -Module 'All,Recovery,Ledger,Experiments'`，20/20 阶段、279 项检查通过。Maven 215 项通过，1 项 DeepSeek 外部实调跳过。浏览器覆盖 12 页、3 种视口，58 张截图，控制台无错误或告警。联调服务已恢复，隔离的压测入库单、实验商品与本轮商城 SKU 已清理。

证据目录 `.local/acceptance/runs/20261230-172750-fffdae/`：总览见 `reports/summary.html`，需求导入与压力对照见 `screenshots/demand-*.png` 和 `screenshots/pressure-*.png`。回测、恢复、长账本和线程复测分别见 `reports/demand-audit.json`、`reports/recovery.json`、`reports/ledger.json`、`reports/thread-experiment.json`。

库管可以从实付件数填写下一周需求，比较到货延迟与需求增长造成的缺货，并在执行后沿版本查到原单。商城与 ERP 分开记账，压力情景只作对照。

## P51–P55 · Chronos 4.3 业务闭环

本版本沿用现有写入接口、权限模型和部署拓扑，新增只读证据拼装与岗位工作台聚合：

**当前状态（2027-01-02）：实现已在工作区，管理端测试、前端构建和网关构建通过；完整 `Run-All.ps1 -Offline` 尚未完成，运行编号 `20270102-212018-94d667` 在 Docker Preflight 阶段停止。因此 P51–P55 暂不标记为已发布。**

| 阶段 | 交付 |
|---|---|
| P51 | `/erp/qms/trace/{code}` 按检验号、批号、采购单或工单查询检验、收货、库存移动和单据关系 |
| P52 | 质量页展示来料、过程和完工批次的处置历史，保留原有放行、返工复检和拒收动作 |
| P53 | `/erp/mfg/trace/{jobId}` 拼装报工、领料、成本、财务来源、凭证和单据关系 |
| P54 | 工作台增加质量待处理、隔离、成本待同步、成本异常和未闭环追溯队列；旧的标量计数保持兼容 |
| P55 | Operations 验收覆盖跨角色链路；桌面端质量页和工单页提供全链路只读证据 |

验收只使用隔离的 `storytelling-acceptance` 数据库；本版本不要求迁移，新增接口均为向后兼容的 GET。

## 交付顺序

| 阶段 | 使用入口 | 结果 |
|---|---|---|
| P7 可解释复盘 | 平行推演 → 复盘 | 逐日核对调拨、盘点和调整 |
| P8 订单需求试算 | [本地导出](../scripts/Export-Demand.ps1) → 导入订单需求 | 生效日和采集起点由导出人提供；3 件可修订为 5 件并恢复 |
| P9 补货压力测试 | [平行推演](../storytelling-ui/src/views/chronos/Simulation.vue) → 压力测试 | 同版本对照，不从压力结果直接建草稿 |
| P10 历史回测 | [订单需求与回测](../storytelling-ui/src/views/chronos/DemandPanel.vue) | 逐仓展示配对周及剔除数，默认保留上周同日 |
| P11 长账本与恢复 | `Ledger`、`Recovery`、`Experiments` | 10 万笔交互时间改善约 52%；停机后追平，重投不重复 |
| P12 可选技术实验 | [Python、Go 离线与本机复核](../scripts/experiments) | 两个实验工具按需调用，Java 为业务规则来源，平台线程仍为默认 |

## P7：把差额讲清楚

**本机验收 `20261230-165011-e1ad46`：** 17 个阶段、225 项检查通过。Maven 测试通过 213 项，跳过 1 项外部接口实调。浏览器覆盖 12 个页面、3 种视口，生成 54 张截图，控制台无错误或告警。查看 `.local/acceptance/runs/20261230-165011-e1ad46/` 下的 `reports/summary.html` 和 `screenshots/actuals-*.png`。

[Scenarios.review](../storytelling-service/src/main/java/com/chennian/storytelling/service/inventory/Scenarios.java) 按基准版本筛选流水，[对账逻辑](../storytelling-ui/src/views/chronos/reconcile.ts) 按仓库和操作类型归集，[复盘明细](../storytelling-ui/src/views/chronos/StockReview.vue) 展示每日结余、差额和单据。沿用现有数据库和接口。

| 顺序 | 交付项 | 验收条件 |
|---|---|---|
| 1 | 在[库存验收](../scripts/acceptance/Inventory.ps1)固定三账号用例 | 库管申请、审批员通过、管理员代执行被拒，版本和两仓余额不变；原申请人重试只入账一次 |
| 2 | 在[复盘抽屉](../storytelling-ui/src/views/chronos/Simulation.vue)增加按仓、按天的对账明细 | 展示昨日差额、今日实际净变动、预计净变动和今日差额；展开可见单号、版本、变动前后数量 |
| 3 | 用[浏览器验收](../storytelling-ui/tests/erp.mjs)复查历史分支 | 复现下表两笔修正；当天标注进行中，未来实绩留空，历史分支不能建草稿；桌面和手机均可读 |
| 4 | 更新[演示说明](CHRONOS.md)并完成回归 | 留下对账截图、三账号断言和全量验收报告，原四种方案的排序不变 |

**验收样例：** 沿用 V2 的 A 仓 80 件、B 仓 0 件，选择首日调 30，首日无其他预计出入库。下面两条路径用各自的测试商品。

| 路径 | A 仓实际流水 | A 仓首日差额 | B 仓首日差额 |
|---|---|---:|---:|
| 接口验收到 V4 | 调出 30，盘点至 48 | 48 − 50 = −2 | 30 − 30 = 0 |
| 浏览器验收到 V5 | 调出 30，盘点 −2，再调整 +7 至 55 | 55 − 50 = +5 | 30 − 30 = 0 |

对账公式：`今日差额 = 昨日差额 + 今日实际净变动 − 今日预计净变动`。首日从基准余额起算，昨日差额为 0。预计净变动取推演结余之差，避免把未满足的需求当成实际出库。分类按[库存操作类型](../storytelling-bean/src/main/java/com/chennian/storytelling/bean/dto/InventoryMovement.java)汇总；若只能看到出库单，就显示出库，不能据此断言销量增长或货物损耗。

## P8：从商城订单生成需求草案

先选一个 SKU，以件为单位明确对应一个 ERP 商品、一个目标仓和生效日期。首版只读汇总，复用[商城订单](../storytelling-service/src/main/java/com/chennian/storytelling/service/mall/MallCoreService.java)的支付时间和子单数量。商城与 ERP 仍各自记账。

1. **取数。** 只统计截止时刻前已模拟支付的子单，按支付日归集，同一子单只计一次。未支付、已取消不计，发货和收货不再加量。汇总使用完整时间窗，不能拿买家最近 100 条订单代替。
2. **试算。** 用过去七个完整自然日的支付件数逐日填入下一周对应星期。显示来源、时间窗、原值和人工修订值，确认后才替换目标仓需求。明确区分完整采集的零销量与数据缺失；映射缺失、单位不符或不足一周时保留手填。
3. **验收。** 同日支付 3 件、取消未付款 2 件、重复模拟支付并完成收货，建议仍为 3 件。人工改为 5 件后重开场景仍按 5 件推演。生成建议前后，ERP 库存版本与商城 SKU 余额分别保持不变。

支付件数只是可观测销量，缺货时可能低估需求。首版不推断流失订单，不处理尚未接入的退款。当前由本地脚本只读汇总，浏览器导入匿名 JSON。修订结果沿用现有场景输入持久化，原值与来源只在当前标签页可见。

## P9：补货压力测试

在同一库存版本下，为每个候选调拨量并排显示正常、到货延迟两天、目标仓需求增加 20%（逐日向上取整）三种独立情景。复用[七日推演](../storytelling-service/src/main/java/com/chennian/storytelling/service/inventory/Forecast.java)，只改变输入。显示首个缺货日、七日缺货件数和最差情景，提供“不调拨”对照。晚于 D7 的到货单独标注，不能在本周提前使用。

**验收：** V2 示例增加 B 仓 D2 到货 10 件，选择调 20。正常情景下 D3 有 30 件可用，七天缺货 0；到货延至 D4 时，D3 缺 10 件，D4 收货不能抹掉这次缺货。原始方案和历史场景保持原值。压力测试只用于比较，采纳时要以最新库存重新推演并走审批。

## P10：用历史数据检验建议

- **对照方法：** 比较 P8 的上周同日值与近四周同一星期几的均值。每次在周初冻结输入，只使用当时已知的订单和映射；随后七天实绩只参与评分。历史映射不可证的样本剔除并报告数量。
- **证据：** 至少准备四周历史和四个互不重叠的七日验证窗口，逐仓展示每日平均绝对误差（件）、累计高估或低估、模拟缺货量和期末余量。用固定样例证明新增未来订单不会改变过去的建议。
- **采纳条件：** 先把平均绝对误差下降至少 10%、同等调拨规则下模拟缺货不增加作为试验目标。样本不足、基线误差已为零或目标未达时保留 P8。模拟数据只能验证计算，不能证明实际收益。

## P11：长账本与故障恢复

| 实验 | 方法与交付物 | 判断依据 |
|---|---|---|
| 长账本回放 | 在隔离商品上生成 1 千、1 万、10 万笔单据，记录[后端回放](../storytelling-service/src/main/java/com/chennian/storytelling/service/inventory/InventoryLedger.java) P95、传输量、[页面](../storytelling-ui/src/views/erp/Chronos.vue)可交互时间和 [Worker](../storytelling-ui/src/views/chronos/timeline.worker.ts) 内存 | 先定基线，再按瓶颈试分段加载或稀疏快照。逐项核对首尾、跨段调拨和随机版本；结果全等且目标指标改善至少 20% 才保留优化，否则沿用全量回放 |
| 报表恢复 | 在本地验收环境暂停 Report，完成含一次调拨的 55 个事件，再恢复消费并重复投递，记录追平时间 | [发布端](../storytelling-admin/src/main/java/com/chennian/storytelling/admin/config/InventoryPublisher.java)待发清空，[投影端](../storytelling-report/src/main/java/com/chennian/storytelling/report/service/InventoryProjection.java)本轮商品恰有 56 条明细，逐仓逐版本与流水一致；不能只看近 30 天待同步计数 |
| 线程复测 | 扩展[现有实验](../scripts/acceptance/Experiments.ps1)，固定账本版本和并发度，交换平台与虚拟线程的测试顺序，保留逐轮数据 | 同看吞吐、P95、内存和数据库连接。两次短账本结果不一致，长账本无稳定收益前保留平台线程 |

## P12：可选技术实验

优先保留 Java 作为业务规则的唯一实现。P10 需要批量分析时，可用 Python 离线分析匿名聚合数据；P11 怀疑压测端受调度影响时，可用 Go 独立复测相同负载。每次只验证一个假设，交付可复现输入、与现有结果的对照和是否保留的结论。不能复现或没有改善就结束实验，不增加常驻服务。

## 每次交付如何验收

所有阶段保留独立审批、原申请人确认执行、版本变化后重新提审的约束。推演、回测和实验不改业务商品库存。长账本只构造独立验收样本并在结束后清理。任何新增数据库结构、公开接口、认证授权或部署配置变更先单独确认。新功能可退回手填推演、现有复盘和原始账本。

在已启动的联调环境先做专项回归，交付前从仓库根目录运行全量验收，按[验收手册](ACCEPTANCE.md)保存运行编号、断言和截图。线程实验会重启 Admin，需显式选中。

```powershell
# 复查库存、审批、实付需求、报表和浏览器
pwsh -NoProfile -File ./scripts/Test-All.ps1 -Module 'Inventory,Workflow,Mall,Report,Browser'

# 每个阶段交付前
pwsh -NoProfile -File ./scripts/Run-All.ps1

# 仅显式选择时执行长账本、恢复与双客户端对照
pwsh -NoProfile -File ./scripts/Test-All.ps1 -Module 'Recovery,Ledger,Experiments'
```
