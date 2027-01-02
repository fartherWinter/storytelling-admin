# Storytelling 一键验收手册

以下步骤用于带测试数据的验收环境。真实业务从[综合版首次启动](ERP_4.md)进入，使用 `Start-All.ps1 -Mode Business`，默认端口 15000。两套环境分别保存凭据、数据库、文件及报告。

在仓库根目录运行以下命令。脚本等待测试结束并返回退出码；成功和失败都保留当前启动的服务，便于复查。

```powershell
pwsh -NoProfile -File ./scripts/Run-All.ps1
```

**环境**：Windows，PowerShell 7.4+，JDK 21+（含 `javac`），Maven，Node.js 20+，npm，Docker Desktop 的 Linux 容器及 Compose。请给 6 个 Java 进程、前端、浏览器、Docker 和 Maven 留出内存。首次运行需要可访问依赖源、Chromium 和镜像仓库；已缓存时可传 `-Offline`。PDF 默认使用 `C:/Windows/Fonts/msyh.ttc,0`，可通过 `REPORT_PDF_FONT` 指定本机中文字体。未安装 Chromium 时可指定 `PLAYWRIGHT_CHANNEL=chrome` 并使用已安装的 Chrome。

**浏览器入口**：[管理端登录](http://127.0.0.1:13000/#/login)。后台账号为 `admin`，首次启动随机生成的密码见 `.local/acceptance/credentials.json` 中的 `AdminPassword`。按网页图片填写验证码。该文件包含数据库等凭据，勿上传或删除。脚本不会在重跑时重置已经修改的账号密码。

| 账号 | 密码字段 | 可体验的功能 |
|---|---|---|
| `admin` | `AdminPassword` | 全部验收页面；可创建会议、部署审批、创建模板与导出 |
| `operator` | `OperatorPassword` | 客户跟进、商品、供应商、采购需求转单、采销制单；查看、加入会议 |
| `keeper` | `KeeperPassword` | 库存预警、采购需求、分批收发与退货、盘点、调拨、补货推演 |
| `approver` | `ApproverPassword` | 独立审核采销单与调拨申请；与本人相关的任务、历史和流程图 |
| `reader` | `ReaderPassword` | 只读报表；本人没有生成记录时列表为空 |
| `finance` | `FinancePassword` | 应收、应付、退款、逾期筛选及部分核销 |
| `manager` | `ManagerPassword` | 只读经营趋势、预警、采销与往来、商城分析和报表 |
| `mallops` | `MallopsPassword` | 商品与规格、履约发货、售后验收、评价与库存对账 |

## 从工作台开始

点顶部指标切换任务。电脑上点击任务行或用 ↑ / ↓ 选行，右侧显示详情；手机上点开任务，再点「返回」回到原搜索结果。客户、供应商、商品及桌面库存列表的「视图」可隐藏列，选择「保存筛选」后下次用「应用筛选」取回条件。「还原」清除该页的个人设置。

| 独立体验 | 路径 | 如何核对结果 |
|---|---|---|
| 工作台 | `keeper` 搜 `DEMO-NB-015`，选 B 仓 | 对照右侧各仓可用量。预警包含当前生效映射指向的未建仓位；库存管理仅统计已存在的库存行。 |
| [进销存与往来](TRADE.md) | `operator` 先建供应商或客户，再建采购或销售单。`approver` 审核，`keeper` 分批收发，`finance` 核销 | 只按实际收发计入应付或应收。未收发时净销售额和应收应付为 0。 |
| [多商品补货](PLANNING.md) | `keeper` 从 B 仓预警「推演补货方案」，手填需求或读取海蓝规格实付 | 核对七天缺货量及估算费用。只做推演不会改库存。 |
| [商城运营](MALL_OPERATIONS.md) | `mallops` 搜 `DEMO-P16-1` 查看订单及运单，再打开「库存对账」 | 可核对商城余额与 ERP 可用量差异，商城履约不会再次扣减 ERP 库存。 |

4.0 专项：`pwsh -NoProfile -File ./scripts/Test-All.ps1 -Module 'Commercial,Warehouse,Operations,Accounting,ErpBrowser'`。`Warehouse` 同时验证工作台和经营推演；`Accounting` 新建临时 MySQL 库，独立验证开账、成本、过账与结账，不会启用主库账套。`ErpBrowser` 的新页面清单、截图和错误记录位于 `reports/erp-browser-results.json`。阶段内的账号、步骤、数值见[实施规格](ERP_4.md)。

[4.1 经营与产能](ROADMAP_P37_PLUS.md)：前端依赖就绪后，在根目录执行 `node storytelling-ui/tests/decisions.mjs` 核对计算样例。服务启动后用 `pwsh -NoProfile -File ./scripts/Test-All.ps1 -Module ErpBrowser` 验证周期切换、快照重算、导出、手机查单和产能试排。除原有页面截图外，查看 `business-review`、`business-risks-mobile`、`capacity-load` 三张专项截图。测试结束清理本轮工单、工艺、商品和经营快照。

[4.2 岗位链与计量](ERP_42.md)：仅使用 `storytelling-acceptance`。按顺序执行，已有服务时 `Test-All` 不重新构建 Java。改过后端请改用 `Run-All.ps1 -Offline -Module 'ERP,Warehouse,Operations,Accounting,ErpBrowser'`。最终验收用不带 `-Module` 的默认 `Run-All`。

```powershell
node storytelling-ui/tests/decisions.mjs
npm.cmd --prefix ./storytelling-ui run typecheck
pwsh -NoProfile -File ./scripts/Test-All.ps1 -Module 'ERP,Warehouse,Operations,Accounting,ErpBrowser'
```

- `Operations` 临时创建只带计划员角色的验收用户，串联确认需求、转采购、独立审核、收货、领料、派工、放行与销售；`Warehouse` 验证销售预留、重复发运、退货、退款和本人快照。`ERP` 验证财务可查、库管拒绝。测试按本轮标识清理样本。
- `Accounting` 只从验收总入口选用，在临时库核对过账来源、负向差异、同步幂等和期末边界。`Browser` 覆盖真实多账号切换与库存、往来返回；`ErpBrowser` 在独立页面注入 503、业务拒绝、写入后响应丢失及会话过期。预期断连按路径断言，真实快照和采购需求各查库核数。资金录入失败只在浏览器隔离表单验证，实际过账看财务临时库。
- 另看 `shortage-evidence`、`joint-schedule`、`execution-review` 三张截图。报告以本轮 `reports/results.json`、`summary.html`、`maven-tests.json`、`browser-results.json`、`erp-browser-results.json` 为准。
- 性能测量需无其他读写，先 `pwsh -NoProfile -File ./scripts/acceptance/Measure-WorkOrders.ps1 -Mode Legacy`，再以 `-Mode Page` 重跑；脚本建立两批样本后清理，在 `.local/p41-50/` 保留计时、简化查询计划和分页一致性结果。

**4.2 操作回归的判定方法**：

|复测入口|原问题与通过条件|
|---|---|
|登录、经营推演、生产计划、资金收付|拦截器和页面曾同时显示失败。一次提交失败只出现一条主提示，字段缺失在原控件定位；登录失败后验证码刷新也失败时，两条独立原因各出现一次。并发会话失效只出现一个登录对话框。|
|单据与消息、报表下载|搜索失败后原先没有就地重试入口。注入 503 后只显示中文重试提示，恢复后搜索词不丢。报表下载失败不再把响应原文或异常直接写到页面；保留业务单号，不显示 SQL、堆栈或追踪号。|
|经营推演 → 保存快照并对比|放行一次真实写入再中断回执。连点只发一次，原内容重试沿用编号；服务端只存一份。收到成功回执后再让读取失败，提示「保存已成功，可重新加载」，刷新即可恢复。生产和资金表单还要验证编辑后换号。|
|工作台、生产计划、往来对账|按 1440×900、1366×768、390×844 分别实点并键盘返回，核对筛选、页码、焦点与滚动。对照本机 `20261231-110536-b3ffa7` 和本轮 `screenshots/` 下的 `dashboard-1366x768.png`、`erp-mfg-plans-390x844.png`：检查末项是否完整、手机长单号能否看全并打开明细。|

独立复测依次选 `-Module ERP`、`-Module Inventory`、`-Module Mall`；跨岗位交互选 `-Module Browser`。

用两个独立浏览器会话体验[经营时间机](CHRONOS.md)：`keeper` 或 `admin` 选择演示商品推演并提审，`approver` 在「调拨审核」通过，原申请人确认执行。两位商城买家走[本地短信投递与 API](API_CONTRACT.md)，不从后台表单登录。会议的自动化测试使用浏览器虚拟采集设备，真人体验需授予浏览器麦克风与摄像头权限。

## 常用命令

```powershell
# 完整复验；本机依赖、镜像和浏览器都已缓存时使用
pwsh -NoProfile -File ./scripts/Run-All.ps1 -Offline
# 续跑上次中断或失败的全量任务
pwsh -NoProfile -File ./scripts/Run-All.ps1 -Resume
# 构建与启动，不做业务验收
pwsh -NoProfile -File ./scripts/Start-All.ps1
# 在当前环境复查指定模块，省去构建/起栈
pwsh -NoProfile -File ./scripts/Test-All.ps1 -Module 'ERP,Inventory'
# 手动选做：暂停并恢复 Report、隔离账本、线程与离线对照
pwsh -NoProfile -File ./scripts/Test-All.ps1 -Module 'Recovery,Ledger,Experiments'
# 一次构建，业务和实验使用同一运行编号
pwsh -NoProfile -File ./scripts/Run-All.ps1 -Offline -Module 'All,Recovery,Ledger,Experiments'
# 查看进程和容器；可在运行中使用
pwsh -NoProfile -File ./scripts/Get-Status.ps1
# 停止本套应用以及专属容器，保留数据库、导出文件、报告和凭据
pwsh -NoProfile -File ./scripts/Stop-All.ps1
```

`Run-All` 和 `Test-All` 默认 `-Module All`，可选 `Smoke,Gateway,Authentication,Conference,ERP,Commercial,Warehouse,Operations,Accounting,Inventory,Workflow,Mall,Report,Browser,ErpBrowser`。传多个名称时用一个逗号分隔的字符串。`Workflow` 会重启专属工作流进程验证恢复，`Smoke` 会注销自己的管理员会话；请等脚本结束再进行手工操作。

`Recovery`、`Ledger`、`Experiments` 要显式选择。仅 `Experiments` 需要本机 Python 和 Go（本次用 Python 3.12、Go 1.26），均只用标准库，期间会分别重启验收 Admin。`Mall` 和 `Browser` 调用本地 Java 回测类，首次使用请先构建。一起执行时 `Browser` 会直接导入 `Mall` 生成的实付快照。详见[实验记录](EXPERIMENTS.md)。

`-PortOffset 100` 将全部端口加 100。首次配置后的入口从 `.local/acceptance/environment.json` 读取偏移。切换前执行 `Stop-All`，然后用 `Run-All -PortOffset 0` 恢复默认。验收只操作 `storytelling-acceptance`，不停止其它端口占用者，不删除持久卷。开发模式另见 [dev](../dev/README.md)。

## 结果和续跑

`Run-All` 返回 0 表示所选阶段全部成功。构建、基础设施、迁移或启动失败时，依赖它们的检查会停止；运行中的某个业务模块失败时，其余模块继续执行，最后返回非零。`Start-All` 的成功只表示构建和启动完成。`Test-All` 只测当前服务，默认不负责打包、迁移或重启整套应用。

`.local/acceptance/progress.json` 是全量入口的阶段检查点。`-Resume` 对照源文件、POM、前端依赖锁、验收脚本、数据库迁移和端口；若上次未成功、指纹一致、构建产物齐全，就复用成功阶段（前端安装失败时可单独复用已通过的后端构建），再检查容器、迁移和进程。已完成任务或任意源码变化会重新验证。`Test-All` 与 `Start-All` 的结果有独立编号，不覆盖前述检查点。中断时已写的明细仍在运行目录。

| 位置（相对于 `.local/acceptance/`） | 内容 |
|---|---|
| `reports/summary.html`、`reports/summary.md` | 最近一次完成的运行、选定阶段、耗时和失败原因 |
| `reports/results.json`、`api-results.json`、`junit.xml` | 运行 ID、模块断言、分阶段结果；JUnit 用阶段作为测试用例 |
| `reports/toolchain.json`、`maven-tests.json` | 运行所用版本、各有测试的 Maven 模块统计 |
| `reports/migration-status.json`、`service-status.json` | 版本校验和及应用、容器就绪情况 |
| `reports/inventory-concurrency.json`、`browser-results.json` | 并发统计、浏览器操作、截图名、错误与告警 |
| `runs/<运行 ID>/reports/demand-*.json` | 商城实付与不完整映射、浏览器样例、可选 Python 逐周复核 |
| `runs/<运行 ID>/reports/ledger.json` | 三级账本回放耗时、传输量、浏览器实测、Worker 堆和核对的版本 |
| `runs/<运行 ID>/reports/recovery.json` | 停机积压数量、启动和追平耗时、重投后的投影核对 |
| `runs/<运行 ID>/reports/thread-experiment.json` | 可选线程实验；按模式与客户端保存每轮吞吐、P95、工作集与 MySQL 连接数 |
| `reports/remaining-issues.md` | 未完成及失败项目，按运行范围解读 |
| `runs/<运行 ID>/reports`、`screenshots`、`logs` | 单次运行独立证据；`logs/` 下还有服务正在写入的日志 |
| `downloads`、`files` | 验收下载样本与报表服务文件；文件名使用独立标识 |

判读时先看 `results.json` 的 `mode`、`modules`、`success`，再进对应运行目录。最近结果中未选模块的专项 JSON 可能为 `null`。如失败，参照[排错手册](TROUBLESHOOTING.md)。

## Chronos 4.3 业务闭环验收

Operations 验收使用隔离前缀调用质量追溯、生产追溯和岗位工作台接口，确认检验、处置、收货、库存、报工、成本来源和凭证能够沿业务编号复核；浏览器验收在质量页和工单页核对全链路只读入口。该部分不写入生产环境，也不修改现有工作流服务。

发布前可执行 `pwsh -NoProfile -File ./scripts/Release-Check.ps1 -Offline` 进行本地门禁检查；需要包含完整验收时追加 `-FullAcceptance`。4.3 的版本范围和证据模板见[发布记录](RELEASE_4_3.md)，后续季度路线见[产品化路线图](PRODUCT_ROADMAP_2027_2028.md)。
