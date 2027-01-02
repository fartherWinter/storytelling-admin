# Storytelling 4.3 发布记录

## 发布范围

4.3 聚焦质量、生产、成本来源和岗位工作台的只读追溯闭环。写入接口、审批边界、库存事务和财务过账规则保持兼容。

| 能力 | 入口 |
|---|---|
| 质量追溯 | `GET /api/erp/qms/trace/{code}` |
| 生产追溯 | `GET /api/erp/mfg/trace/{jobId}` |
| 生产财务来源 | `GET /api/erp/accounting/sources/production/{jobId}` |
| 版本化质量追溯 | `GET /api/v1/erp/qms/trace/{code}` |
| 版本化生产追溯 | `GET /api/v1/erp/mfg/trace/{jobId}` |

## 验收要求

- 质量追溯只能通过持久化编号、外键和业务号关联，不使用模糊匹配。
- 无权限账号不能读取对应域的聚合项。
- 空结果、非法编号、未知工单和重复读取返回清晰业务错误。
- 追溯接口只读，不创建库存、生产、财务或工作流记录。
- 旧入口和 `/api/v1` 入口返回同一业务结果。

## 发布证据

发布前填写以下信息：

- 运行编号：
- `reports/summary.html`：
- `reports/results.json`：
- `reports/maven-tests.json`：
- `reports/browser-results.json`：
- `reports/erp-browser-results.json`：
- 未执行专项及原因：
- 已知限制：

## 回滚

4.3 不新增数据库迁移。回滚代码后保留原有 P41–P50 接口和页面；追溯入口消失不会改变库存、财务和生产数据。

## 当前验证状态（2027-01-02）

- `pwsh -NoProfile -File ./scripts/Release-Check.ps1 -Offline`：通过；决策样例、前端类型检查、前端生产构建、管理端 149 项测试和 `git diff --check` 均通过。
- `mvn -pl gateway -am test`：通过；网关配置可编译。
- `pwsh -NoProfile -File ./scripts/Run-All.ps1 -Offline`：运行编号 `20270102-212018-94d667`，在 Preflight 阶段因 Docker Desktop Linux 引擎未运行而停止，未执行业务断言。
- 4.3 在 Docker 引擎恢复后，必须重新执行完整 `Run-All`，并把 `summary.html`、`results.json`、浏览器报告和截图路径补入本记录。

## 后续产品化实现（本地工作区）

以下改动已在 4.3 基线之上完成，仍需随完整验收一起纳入后续版本发布：

- 角色已分配/未分配用户接口改为数据库分页，并应用现有数据范围规则。
- 工作流任务提醒保存为 Flowable 任务局部变量，支持未来时间校验、任务不存在错误和取消提醒。
- 物流统计接口按时间范围返回状态计数、履约率和平均送达时长，不再返回占位字符串。
- 系统用户组查询、岗位查询、头像更新、批量导入和 CSV 导出已接入真实服务逻辑。
- 岗位选择列表和岗位删除补齐关联校验。
- 客户产品推荐改为读取订单明细和启用商品，按历史购买类别与数量计算匹配分数，排除已购买商品，不再返回固定模拟商品。

对应验证：

- `mvn -pl storytelling-service -am test`：通过，46 项测试（1 项跳过）。
- `mvn -pl storytelling-system -am test`：通过。
- `mvn -pl storytelling-admin -am -DskipTests compile`：通过。
- `mvn -pl storytelling-workflow -am -Dtest=WorkflowControllerTest test`：通过，15 项测试。
- `mvn -pl storytelling-api -am -DskipTests compile`：通过。

`storytelling-product`、`storytelling-inventory`、`storytelling-payment` 和 `storytelling-user` 当前仍未纳入主 reactor；其中 `storytelling-user` 的独立构建被旧 `javax.validation` 依赖和缺失的 `common.result.Result` 阻断。该问题保留在 2027 Q2 的模块收敛范围内，不能视为已发布能力。
