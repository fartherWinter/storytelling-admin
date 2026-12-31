# Windows 验收排错

## 缺料、对账与履约复盘

- **提示保存已成功但看不到新记录**：重读当前页。断网没有回执时先核对业务号，原样重试保持请求编号；改动内容视为新请求。会话失效后重新登录，不粘贴凭据、令牌或完整请求体。
- **生产和风险页缺料数不同**：先核对是否选了历史快照或压力情景，再对照交期、仓库、已领、预留、前序占料和分批收货。摘要超过 100 单时等分页核对完成，待核实不能解释为已解决。
- **有交期而没有预计完工**：核对采购是否获批、是否已逾期、子计划是否实际放行、绑定设备是否停机，以及 90 天窗口。列表筛选不改变全量竞争。不要为消除警告修改原交期。
- **待同步和确有差异**：从成本或月结定位来源。先区分期初、直接核销、资金单分摊；核对原单号、库存业务号、凭证和借贷，再由有权岗位按原流程处理。复盘未开账时没有可比现金；实际净发货不代表现金回款。
- **旧快照缺少名称或原单无法匹配**：按原存商品仓键、完整单号核实，不能用现在的商品名猜测历史依据。复盘只反映有权查看的单据。详见[口径与示例](ERP_42.md)。

先确认运行 ID。`runs/<ID>/reports/summary.md` 给出失败阶段，`remaining-issues.md` 列出未执行项；运行中的进度见 `.local/acceptance/progress.json`，日志见 `.local/acceptance/logs/`。以下命令都在仓库根目录执行。

| 现象 | 处理 |
|---|---|
| 管理端请求失败 | 在浏览器开发者工具的「网络」面板选中对应请求，从响应头复制 `X-Request-Id`，用它查 `.local/acceptance/logs/gateway.log`，确认路由、状态和耗时。页面提示只显示错误原因。 |
| 申请显示「待同步」 | 确认 Workflow 就绪，在申请列表重试同一笔。若已显示「已失效」，说明原库存版本已经改变，需要重新推演。 |
| 账本已变但仓库动向未更新 | 点「更新动向」，查看待同步数量。主库 `domain_event_outbox.published_at` 为空时查 Admin 与 RabbitMQ，已发送则查 Report 消费日志和[投影核对查询](DATABASE.md)。 |
| `Preflight` 找不到工具，或 Docker 非 Linux | 从 PowerShell 7.4+ 启动；检查 `javac -version`、`mvn -version`、`node --version`、`docker compose version`。使用 JDK 21+、Node 20+ 和 Docker Desktop Linux 容器。 |
| `run.lock` 被占用 | 另一次验收或启动正在执行。运行 `pwsh -NoProfile -File ./scripts/Get-Status.ps1` 查看当前状态。进程退出时锁会自动释放；不需要删锁文件。 |
| 端口冲突 | 保留其它项目的监听进程。执行 `Stop-All.ps1` 后使用 `Run-All.ps1 -PortOffset 100` 整组迁移，地址见 `environment.json`。 |
| `BackendBuild` 或 `FrontendBuild` 失败 | 检查 `maven.log`、模块 `target/surefire-reports`、`npm-ci.log`、`vite-build.log`、`playwright-install.log`。缺少缓存时去掉 `-Offline`。不要只重打单个依赖共享组件的模块；手工构建请在根目录使用 `-am`。 |
| Windows 无法替换 JAR | 先结束占用 `target` 中对应文件的本项目开发任务，或使用其原启动工具停止。验收进程运行 `.local/acceptance/apps` 下的副本。避免另外开一个 Maven 进程并发改写同一目录。 |
| Docker 健康检查失败 | 执行 `pwsh -NoProfile -File ./scripts/Get-Status.ps1`，再看 Docker Desktop 中对应服务日志。保留凭据与命名卷的配对；不要用删除卷处理密码问题。 |
| 迁移校验不同 | 还原已执行版本的原始字节，包括行尾；变更通过新增版本提交。具体表归属见[数据库](DATABASE.md)。不要批量导入旧 `sql/`。 |
| 进程退出或启动超时 | 查看 `logs/<应用>.log` 与 `.err`。数据库有两个 catalog，检查独立工作流连接的是 `storytelling_workflow`。验证失败后如需重启，先 `Stop-All` 再 `Run-All -Resume`。 |
| 401、403 或页面跳转 | 先按[账号权限](ACCEPTANCE.md)确认角色。检查 UI 地址是否为验收端口、网关路由是否匹配、登录账号是否被停用。自动化会注销其测试会话，手工体验在跑完后重新登录。 |
| `Browser` 失败 | 查 `browser-results.json` 的 `failure.phase`、`errors` 和运行目录内 `failed-*.png`；仅重测可执行 `pwsh -NoProfile -File ./scripts/Test-All.ps1 -Module Browser`。 |
| PDF 缺字或导出失败 | 检查本机中文字体、`REPORT_PDF_FONT` 及 `.local/acceptance/files` 写入权限。下载样本在 `downloads/`，失败状态和错误摘要在 `report_record`。 |

用 `Test-All.ps1 -Module 'Smoke,Gateway'` 区分网关配置和业务逻辑问题。完整续跑命令：`pwsh -NoProfile -File ./scripts/Run-All.ps1 -Resume`。自动化和浏览器报告只保留必要检查信息；应用的原始本地日志应按本机开发资料保管。
