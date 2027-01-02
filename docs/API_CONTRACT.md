# 本地联调 API 契约

## 4.2 增量读取

以下为网关后的业务路径，沿用原会话及响应封装。表中均为 GET；多项权限以「且」连接时须全部具备。没有新增写端点。旧工单无参请求、推演创建和重算、原始逐日 CSV 继续可用。

|路径|权限与参数|响应及限制|
|---|---|---|
|`/erp/mfg/work-orders`|`erp:mfg:plan` 或 `erp:mfg:jobs`。传 `page` 才启用新模式，正整数；`size` 1–100 默认 15；`keyword` 最长 100，匹配完整或部分工单号、商品名或编码；`state` 为原工单状态；`shop=true` 排除计划中和作废|`total,rows`，创建时间和 ID 倒序，计划含 `gaps` 种数；页外占用仍参与。不返回全部历史明细。|
|`/erp/mfg/work-orders/{id}`|同上，完整 UUID|`job,needs,reports,moves`，`needs` 含 `issued,available,inbound,prior_need,shortage,purchase_id,child_id`。|
|`/erp/mfg/work-orders/options`|同上，必选 `group=plan/dispatch/issue` 之一|分别取计划基础资料、派工设备与员工、领料批次。|
|`/erp/mfg/work-orders/{id}/purchases`|`erp:mfg:plan` 且 `erp:purchase:list`|查看同仓同料有效采购余量与本单直接关联采购；`linked` 区分关联，`remaining` 只在有效状态下抵扣。|
|`/erp/mfg/work-orders/schedule`|`erp:mfg:plan` 且 `erp:mfg:view`|`asOf,jobs,needs,centers,steps,devices`。`needs` 为未领齐项，`shortage` 按交期，`ready_on` 为可靠齐套日，空值见 `reason`。与列表筛选无关。|
|`/erp/accounting/costs`|沿用 `erp:accounting:cost` 和必填 `period`|`costs` 行增加可空 `orderId`。仅兼有 `erp:settlement:list` 且能按库存业务号匹配采销原单时有值。|
|`/erp/accounting/pending-sources`|`erp:accounting:cost` 且 `erp:settlement:list`|待同步库存、原单收付，带库存业务号或流水、原单 ID（有关联时）。未开账先核期初。|
|`/erp/accounting/sources/{orderId}`|上述两权且 `erp:accounting:voucher`、`erp:accounting:cash`|`fulfilled,settled` 为明细汇总的净履约、净核销，`balance` 为原单余额。`fulfillmentDifference,settlementDifference` 分别为原单金额减明细汇总；`difference` 为过账往来与应记金额之差，尚不能比对时为空。`state,rows` 提供状态和逐笔依据。|
|`/erp/insights/shortages`|`erp:insights:view`；`horizon=7/30/90`，默认 30|按查询时点重新计算当前基线，`page` 默认 1，`size` 1–100 默认 100。|
|`/erp/scenarios/business/{id}/shortages`|`erp:insights:view` 且本人快照；`scenario=baseline`（默认）或 `stress`，分页同上|两类缺料端点均返回 `total,rows`，总数按物料行。含事件 `date`、原 `due`、类型、完整单号、商品仓键、来源、需求、可用、预留、分配、差额和预计采购。旧快照 `source` 可空。|
|`/erp/scenarios/business/{id}/review`|沿用本人及经营查看权限；仅返回有相应计划、采购或销售列表权限的执行明细|保留 `day,partial,expected,revenue,cash`，增加 `from,until,asOf,cashDifference,execution`。`execution` 按完整单据、类型和商品仓键匹配，`expected,stress,actual,difference` 单位为件，`links` 为当前关联。未开账现金可缺省。|

转采购需求和转半成品计划均由用户在当前计划确认，仍调用原 `POST /erp/mfg/mrp/supply`；权限、参数、请求编号和事务约束见[生产说明](ERP_OPERATIONS.md)。计算时点及样例见[4.2 口径表](ERP_42.md)。

[4.0 菜单与接口索引](ERP_4.md)覆盖工作台、仓储与经营推演；[销售采购](ERP_COMMERCIAL.md)、[财务](ERP_ACCOUNTING.md)、[生产与项目](ERP_OPERATIONS.md)列出其余接口与验收样例。Business 通过 `http://127.0.0.1:20100/api` 提供同一组管理端接口，买家模拟支付与本地短信只在验收环境使用。

本文描述 `acceptance` 环境通过 [Gateway 路由](../gateway/src/main/resources/application-acceptance.yml) 接入的业务流程。默认 HTTP 根地址为 `http://127.0.0.1:18100/api`，以下路径均接在此地址后；例如 `POST /erp/customer/page` 实际请求 `/api/erp/customer/page`。启用端口偏移后以 `.local/acceptance/environment.json` 为准。UI 默认在 `http://127.0.0.1:13000`，通过同源 `/api` 代理访问。

| 路径 | 目标服务 | 默认端口 | 转发 |
|---|---|---:|---|
| `/sys/**`、`/erp/**` | Admin | 18085 | 去掉首段 `/api` |
| `/conference/**`、`/conference/ws/**` | Admin HTTP / WebSocket | 18085 | 保留 `/api` |
| `/system/**` | System | 18081 | 去掉首段 `/api` |
| `/workflow/**` | Workflow | 18083 | 去掉首段 `/api` |
| `/mall/**` | API，启用 `mall-core` | 18086 | 去掉首段 `/api` |
| `/report/api/**` | Report | 18084 | 去掉首段 `/api`；完整模板路径为 `/api/report/api/templates` |

## 请求与错误

- 认证请求使用 `token` 请求头，值是登录结果中的原始令牌。后台与商城买家各有会话。验证码、登录和会议 WebSocket 的一次性票据流程见下文。
- JSON 请求用 `application/json`；标注“表单”的字段用查询参数或 `application/x-www-form-urlencoded`。批量接口即使只有一行也传 JSON 数组。URL 中的参数值需要编码。
- 通常返回 `{"code":"200","msg":"…","data":…}`；Workflow 使用 `success`、`code`、`message`、`data`。先判断 HTTP 状态，再核对业务码 `String(code) === "200"`。HTTP 200 也可能带失败码；`data: false` 可以是成功的取消收藏或资格查询结果。下载文件和流程图直接返回二进制。
- 认证失败通常为 HTTP 401，无权限为 403；某些不可见资源返回 404。业务校验可能返回 HTTP 400 或带失败码的 JSON。请求已发送但结果未知时，库存接口须用原业务编号和原内容重试。
- 后台分页传 `current`（从 1 开始）、`size`，结果在 `data.records`、`data.total`。商城分页通过 JSON 请求体传递，单页最多 100 条。会议最近房间、报表列表和审批列表有自己的格式。

## 登录、账号与角色

后台登录均为 POST。先调 `/sys/login/captchaImage` 取得验证码图片和 `data.uuid`，再向 `/sys/login/login` 传 JSON `{userName, passWord, uuid, code}`，注意 `passWord` 的大小写。使用返回的 `data.key` 调 `/sys/login/getInfo`（`user`、`roles`、`permission`）、`/sys/login/getRouters`（菜单树）或 `/sys/login/logout`。不要把登录结果写入日志。

System 下列接口也均为 POST。用户和角色查询分别需要 `system:user:*`、`system:role:*` 中对应的 `list`、`query` 权限；新增、修改、删除和重置密码分别检查具体操作权限。

| 路径 | 输入和行为 |
|---|---|
| `/system/user/page`、`/system/role/page` | 表单分页，支持按 `userName` 或 `roleKey`、`status` 等筛选。 |
| `/system/user/info/{id}`、`/system/role/info/{id}` | 返回单条及关联信息。Admin 兼容读入口为 `/sys/sysUser/getInfo/{id}`、`/sys/role/getInfo/{id}`。 |
| `/system/user/add`、`/system/user/update` | JSON `userName, nickName, password, deptId, roleIds, postIds, status`；更新传 `userId`。更新时省略关联数组表示保留，传空数组表示清除相应关联。 |
| `/system/role/add`、`/system/role/update` | JSON `roleName, roleKey, roleSort, status, menuIds, dataScope, deptIds`；更新传 `roleId`。自定义部门范围用 `dataScope:"2"` 和 `deptIds`。 |
| `/system/{user或role}/changeStatus`、`/system/{user或role}/remove/{ids}` | 状态变更传对应 ID 和 `status`，`0` 启用、`1` 停用；删除按路径 ID。 |
| `/system/user/resetPwd` | 表单 `userName, password`；重置密码或停用账号会使原会话失效。 |
| `/system/user/deptTree`、`postTree`、`roleTree` | 用户编辑所用的部门、岗位、角色选择器，后两项同样以 `/system/user/` 开头。 |
| `/system/menu/roleMenuTreeselect/{roleId}`、`/system/dept/roleDeptTreeselect/{roleId}` | 读取授权树和 `checkedKeys`，分别需要菜单和部门列表权限。 |

用户数据范围 `1` 全部、`2` 自定义部门、`3` 本部门、`4` 本部门及下级、`5` 仅本人。角色停用会影响现有会话的后续访问。验收角色：`operator` 维护 ERP 基础资料并可查看、加入会议；`keeper` 查商品和管理库存；`approver` 使用审批；`reader` 只读报表。具体授权见 [V011](../dev/database/V011__business_roles.sql) 和 [V012](../dev/database/V012__system_and_conference_actions.sql)。

## ERP 基础资料

以 `/erp/{domain}` 为前缀，`domain` 取 `customer`、`product` 或 `supplier`。均使用 POST：`/page`（表单筛选和分页）、`/info/{id}`、`/add`、`/update`、`/changeStatus`（后三者用 JSON）、`/remove/{ids}`。修改或切换状态必须传对应主键。写入结果为影响行数，可通过编码筛选回读。权限按 `erp:{domain}:list/add/edit/remove` 分开检查。

| 业务 | 字段与约束 |
|---|---|
| 客户 | `customerId, customerCode, customerName, customerType, contactPerson, contactPhone, email, status`。`status` 为 `1` 正常、`0` 停用。 |
| 商品 | `productId, productCode, productName, categoryId, unit, purchasePrice, salePrice, minStock, maxStock, status`。价格非负，`0 ≤ minStock < maxStock`；`status` 为 `1` 启用、`0` 停用。分类取自 `GET /erp/product/categories`。 |
| 供应商 | `supplierId, supplierCode, supplierName, supplierType, contactPerson, contactPhone, status`。状态为 `active`、`inactive` 或 `cooperation`。 |

`POST /erp/customer/followup/add` 传 `customerId, followupType, followupContent` 等字段，跟进人取自会话；`POST /erp/customer/followup/{customerId}` 查记录。`POST /erp/customer/statistics` 统计现有客户及跟进情况。客户和供应商按 `partnerId` 关联[采销与履约历史](TRADE.md)。

## 岗位工作台

以下查询使用后台会话。服务器按业务权限判断，页面根据同一授权显示入口。

| 方法 | 数据和范围 |
|---|---|
| `GET /erp/planning/alerts` | `targetId`、`keyword`、`current`、`size`，返回仓位 `records,total`；已映射但未建仓位标记 `missing`。 |
| `GET /erp/workbench/positions?productId=…` | 各启用仓的 `quantity`、`locked` 和 `available`，没有库存行时按零显示。 |
| `GET /erp/workbench/activity` | 含今天的七个自然日，`dayLabel, purchases, sales` 为按履约日扣除当日退货后的金额。 |
| `GET /erp/workbench/transfers` | 本人调拨，按 `state`、`keyword`、`current`、`size` 查询，`APPROVED` 表示待执行。 |
| `GET /workflow/transfer-approvals/queue` | `scope=pending/reviewed/mine` 分别查待本人复核、本人已审、本人发起；按业务编号或商品搜索。 |
| `GET /erp/trade/summary`、`GET /mall/admin/summary` | [采销、应收应付](TRADE.md)与[商城三类待办](MALL_OPERATIONS.md)。补货映射和决策存档见[补货契约](PLANNING.md)。 |

## 库存

`erp:inventory:list` 允许 `GET /erp/inventory/warehouses`、`/statistics`、`/alerts` 以及 `POST /erp/inventory/page`（表单 `productId, warehouseId, current, size` 等）、`/product/list`（表单选商品）、`/history/{productId}?warehouseId=…`（可省略仓库）。这些相对路径均以 `/erp/inventory` 为前缀。预警按可用量判断：小于等于商品下限为 `1`，大于等于上限为 `2`，其余为 `0`。

| POST 路径 | JSON 示例 | 权限 / 数量语义 |
|---|---|---|
| `/erp/product/stock/42` | `{"businessNo":"p42-in","warehouseId":1,"quantity":100,"type":"in"}` | `adjust`；`in` 增加，`out` 扣减，商品 ID 取路径。 |
| `/erp/transfer-plans` | `{"businessNo":"p42-move","productId":42,"revision":2,"warehouseId":1,"targetWarehouseId":2,"quantity":30,"reason":"门店补货"}` | `transfer`；仅创建草稿。可传 `branchId`，需与本人推演分支一致。旧 `/erp/inventory/transfer` 拒绝直调。 |
| `/erp/inventory/stocktake` | `[{"businessNo":"p42-count","productId":42,"warehouseId":1,"quantity":48}]` | `stocktake`；按盘点后的绝对数量入账，单批 1–50 行，同一业务编号，不可重复商品和仓库组合。 |
| `/erp/inventory/adjust` | `{"businessNo":"p42-adjust","productId":42,"warehouseId":1,"quantity":50}` | `adjust`；设置绝对数量。 |

示例 ID 需换成实际值。所有权限前缀为 `erp:inventory:`。`businessNo` 区分大小写，匹配 `[A-Za-z0-9._:-]{1,80}`；可选 `reason` 最多 200 字。相同操作人、操作及行内容（含顺序）重放同一编号不会重复记账。数量为整数，出入库和调拨必须大于零，盘点和调整可为零，余额不得低于锁定量。业务失败整笔回滚。`operationType` 依次为入库 `1`、出库 `2`、调拨 `3`、盘点 `4`、调整 `7`。

## 经营时间机

回放、推演需要 `erp:inventory:list`，调拨草稿、提交、查询本人、执行需要 `erp:inventory:transfer`，复核需要 `workflow:transfer:review`。日期时间按本地验收数据库日历解释。

| 请求 | 契约 |
|---|---|
| `GET /erp/inventory/timeline?productId=42` | 可选 `warehouseId`、`from`（含）、`to`（不含），时间传 ISO 本地日期时间。调拨两条流水共享同一 `revision`，按仓筛选仍返回整单。 |
| `GET /erp/inventory/replay?productId=42&revision=2` | 省略版本取最新。`0` 代表期初；返回 `revision`、`latest` 和以仓库 ID 为键的 `positions`。 |
| `POST /erp/simulations` | `{productId, revision, assumptions:{sourceId,targetId,days}}`，`days` 必须是七个 `{sourceIn,targetIn,sourceDemand,targetDemand}` 非负整数对象。返回场景 ID 和不调拨基准分支。 |
| `GET /erp/simulations?productId=42`、`GET /erp/simulations/{id}/compare` | 本人最近 50 个场景；详情按总缺货升序、调拨量升序返回分支。 |
| `POST /erp/simulations/{id}/branches` | `{"quantity":30}`；同场景同数量复用分支。模拟不会提交库存单据。 |
| `GET /erp/simulations/{id}/branches/{branchId}/review` | 至多七天，返回两仓实际数量、实际减预测的差额、相关流水；`partial=true` 表示当天尚未结束。 |
| `GET /erp/transfer-plans`、`GET /erp/transfer-plans/{id}` | 本人最近 100 个申请和单笔详情。 |
| `POST /erp/transfer-plans/{id}/submit` | 冻结并发起专用 Flowable 审核；失败后以原 ID 重试。Workflow 从 Admin 取得冻结快照。 |
| `GET /workflow/transfer-approvals/mine`、`GET /workflow/transfer-approvals/inbox` | 前者为本人提交的审批状态，后者为其他人待审申请和本人审核记录。 |
| `POST /workflow/transfer-approvals/{id}/decision` | `{"approved":true,"comment":"同意"}`；驳回必填意见，最多 500 字。管理员也不能自审。 |
| `POST /erp/transfer-plans/{id}/execute` | 仅原申请人可执行。通过后版本仍匹配才入账，重试返回 `EXECUTED`；版本变化返回 `STALE`，需重新推演、申请。 |

## 会议与 WebSocket

HTTP 前缀为 `/conference/rooms`。会议权限前缀为 `conference:room:`。房主和参会人身份取后台登录会话。

| 请求 | 契约 |
|---|---|
| `POST /conference/rooms` | `create`；JSON `name, description, isPrivate, password, maxParticipants`。返回 `roomId` 等房间信息。私密会议设置入会密码。 |
| `GET /recent?pageNum=1&pageSize=10&status=…`、`GET /{roomId}`、`GET /{roomId}/participants` | `view`；最近房间列表、房间详情、成员。`status` 可省略。 |
| `POST /{roomId}/join`、`POST /{roomId}/leave` | `join`；加入时可传 `displayName, password, audioEnabled, videoEnabled`。离会时无需提交用户 ID。 |
| `POST /{roomId}/ticket` | `join`；入会后获取 `data.ticket`，票据绑定房间和当前成员，有效期 30 秒，只能使用一次。 |
| `PUT /{roomId}`、`DELETE /{roomId}`、`DELETE /{roomId}/participants/{userId}` | 房主且具备 `update`、`delete`、`manage` 中对应权限。更新传 `{"operation":"PAUSE"}`，操作可为 `START`、`PAUSE`、`RESUME`、`END`；两个 DELETE 分别为关闭会议和移出参会人。 |

升级连接到 `ws://127.0.0.1:18100/api/conference/ws/{roomId}?ticket=…`，首次发送 `{"type":"join","roomId":"…"}`，等待 `room_joined` 获取 `peerId`。重连需重新领票。发送 `{"type":"chat_message","content":"…"}` 聊天；`media_state_change` 带 `mediaType, enabled`；WebRTC 的 `offer`、`answer`、`ice_candidate` 带 `targetPeerId` 及对应 `offer`、`answer`、`candidate`。服务端仅在房间内转发。音视频由浏览器协商，WebSocket 验收覆盖双人互发与重连，不能据此推断真实网络下的媒体质量。客户端参考 [conference.js](../storytelling-ui/src/api/conference.js)。

## 两级审批

前缀 `/workflow/approval`。部署、挂起、恢复需要 `workflow:admin`，其他审批入口需要 `workflow:approval:use`。审批操作只允许当前处理人，审批列表和详情限制在申请人、当前处理人、参与过审批的用户或管理员。

| 请求 | 契约 |
|---|---|
| `POST /deploy` | 部署内置两级流程及表单，返回 `deploymentId, processDefinitionKey, templateId`。 |
| `POST /start` | JSON `title`（必填，最多 120 字）、`reason`（必填，最多 2000 字）、可选 `firstApproverId, secondApproverId`（字符串）。未指定的审批人默认为当前用户。 |
| `GET /list`、`GET /{instanceId}` | 列表返回 `items, userId, admin, deployed`，最多 100 条。详情含 `formId, form, revisions, history, status, taskId, assignee, delegated, suspended`。 |
| `POST /task/{taskId}` | JSON `approved` 布尔值、`comment` 最多 1000 字，驳回必须给原因。每次处理后使用响应中的新 `taskId`。 |
| `POST /task/{taskId}/resubmit` | 仅申请人在驳回后用 `title, reason` 重新提交，保留原表单 ID 和版本历史。 |
| `POST /task/{taskId}/transfer`、`POST /task/{taskId}/delegate` | JSON `targetId, comment`。转办改变处理人；委派接收人提交意见后交回原处理人决定。 |
| `POST /{instanceId}/suspend`、`POST /{instanceId}/resume` | 挂起时禁止处理任务，恢复后继续。 |
| `GET /{instanceId}/diagram` | 返回 PNG。`GET /workflow/instance/{instanceId}/history` 是管理员查询引擎历史的独立入口。 |

正常流转为 `REVIEW → CONFIRM → APPROVED`；驳回进入 `REJECTED`，申请人修改后回到 `REVIEW`。终态没有活动任务。实例 ID 标识整份申请，任务 ID 仅标识当前步骤。业务表单和操作历史使用独立工作流库，见 [DATABASE.md](DATABASE.md)。

## 报表中心

前缀 `/report/api`。管理员维护模板、生成和下载报表；普通用户需要 `report:center:view`，仅允许 GET，生成记录按所属用户过滤。其他用户的文件可能返回 404。

| 请求 | 契约 |
|---|---|
| `GET /templates`、`GET /templates/{id}` | 可按 `templateName, templateType, status` 筛选列表；详情按模板 ID。 |
| `POST /templates`、`PUT /templates/{id}`、`DELETE /templates/{id}` | 新建 JSON 示例 `{"templateName":"客户清单","templateType":"customer","dataSourceType":"customer"}`。更新可传 `description` 等变更字段。 |
| `GET /formats`、`POST /reports/generate?templateId=…&reportName=…&reportFormat=xlsx` | 验收支持 `xlsx, csv, pdf`。生成的 JSON 体为筛选条件，返回报表记录，下载使用该记录的 `id`。 |
| `GET /reports`、`GET /reports/{id}` | 列表可按 `reportName, templateId, status` 筛选；状态 `0` 生成中、`1` 完成、`2` 失败，生成失败可查看 `errorMsg`。 |
| `GET /reports/{id}/download` | 完成且文件存在、未过期时返回二进制，文件名见 `Content-Disposition`。成功下载后 `downloadCount` 增加。 |
| `GET /inventory-activity` | 近 30 个自然日按仓汇总的增加、减少、净变化和流水数。数据来自异步投影，调拨在两仓各计一条。 |
| `GET /inventory-activity/pending` | 同一窗口内仍有仓库流水尚未同步的商品事件数。调拨缺一侧也计为待同步。 |

`dataSourceType` 仅支持 `customer`、`product`、`inventory`。筛选条件支持 `from`、`to`（按创建日期，含结束日）、`status`，仅库存允许 `warehouseId`。例如 `{"status":1}` 筛选正常客户。未知的非空筛选字段会导致生成失败。模板使用固定的业务查询，数据来自 ERP。

## 商城

前缀 `/mall`。验收启用 `acceptance,mall-core`。[MallCoreController](../storytelling-api/src/main/java/com/chennian/storytelling/api/controller/mall/MallCoreController.java) 提供买家及原有目录接口；[MallOperationsController](../storytelling-api/src/main/java/com/chennian/storytelling/api/controller/mall/MallOperationsController.java) 提供 `/mall/admin` 下的员工接口。员工需有 `mall:operations:view`，商品及 SKU 维护另需 `mall:catalog:edit`，评价审核与回复另需 `mall:review:manage`。完整的订单分页、运单、售后、对账与统计口径见[商城运营](MALL_OPERATIONS.md)。目录查询也需登录。收藏、资格查询、发布及点赞使用买家 `token`；买家 ID 来自当前会话，路径、查询或请求体中的 `userId` 不能指定其他账号。

验收环境的 `POST /login/sendSms` 传 `{"mobile":"…"}`，返回 `uuid`，仅向预置的验收买家本地投递，验证码有效期 2 分钟且一次有效。`POST /login/loginMobile` 传 `{mobile,uuid,code}`，返回 `data.userId` 和 `data.token`，会话有效期 1 小时。`POST /login/logout` 注销当前买家。自动化通过 [Get-MallIdentity](../scripts/acceptance/Api.ps1) 走该流程，不连接真实短信服务。

| 请求（相对 `/mall`） | 契约 |
|---|---|
| `GET /category/top`、`GET /category/home` | 列出启用且展示的分类。 |
| `POST /orders`、`GET /orders` | 买家提交 `{"orderNo":"demo-001","skuId":1,"quantity":2}`，服务端定价并扣减可售库存。重试使用相同订单号、SKU 和数量。查询仅列出本人最近 100 单。 |
| `POST /orders/{id}/cancel`、`POST /orders/{id}/simulate-payment` | 仅本人待支付订单（0）可取消（4）或模拟支付（1）。取消归还库存。 |
| `POST /orders/{id}/ship`、`POST /orders/{id}/receive` | 管理员为已支付订单发货（2），买家本人确认收货（3），随后可评价。重复请求目标状态返回当前单。 |
| `POST /product/page`、`POST /product/search`、`POST /product/category/{id}` | JSON 分页 `{current,size}`。前两者支持查询参数 `keyword`（商品编码或名称）、`categoryId`。 |
| `GET /product/{id}`、`POST /product` | 查看商品；创建传 `productCode, productName, categoryId, salePrice` 等，返回新商品 ID。 |
| `GET /product-sku/product/{productId}`、`GET /product-sku/{id}` | 列表只返回启用项，默认项在前；停用项详情需具备目录维护权限。 |
| `POST /product-sku`、`POST /product-sku/batch` | 单个对象或对象数组，字段 `productId, skuCode, skuName, salePrice, stock, status, isDefault` 等；返回 ID 或 ID 数组。 |
| `PUT /product-sku/{id}` | JSON 可修改 `skuCode, skuName, skuAttributes`，不能更换所属商品。 |
| `PUT /product-sku/{id}/price?salePrice=12.50` | 可传 `salePrice, marketPrice, costPrice` 中一项或多项，价格非负、最多两位小数。 |
| `PUT /product-sku/{id}/stock?operationType=in&stockQuantity=3` | `in` 增加、`out` 扣减、`set` 设置绝对量。此接口不使用 ERP 业务编号，增减量请求不可盲目重发。 |
| `PUT /product-sku/{id}/status?status=0`、`PUT /product-sku/{id}/default` | `1` 启用、`0` 停用。默认项必须启用，停用时选取剩余启用项；商品库存和售价随之更新。 |
| `PUT /product-sku/batch/stock`、`PUT /product-sku/batch/price`、`PUT /product-sku/batch/status?skuIds=1,2&status=1` | 库存和价格传对象数组，每项带 `skuId` 及对应变更字段；状态使用查询参数。单批 1–100 行，有一行失败则整批回滚。 |
| `POST` / `DELETE /product-favorite?productId=…` | 加入或移除收藏，重复操作幂等，返回操作后的收藏状态。`GET /product-favorite/check?productId=…` 查询，`POST /product-favorite/user/{userId}` 分页列出自己的收藏。 |
| `GET /product-review/check-reviewable?productId=…&orderId=…`、`GET /product-review/user/{userId}/reviewable` | 返回是否可评价、可评价订单商品列表。订单必须归本人、已完成（`status=3`）、含该商品、此前未评价。 |
| `POST /product-review` | JSON `orderId, productId, skuId, content, rating`，可选 `skuId` 必须匹配购买明细。内容 1–2000 字，评分 1–5。成功返回待审核评价 ID。 |
| `POST /product-review/pending-audit`、`PUT /product-review/{id}/audit?status=1&auditRemark=…` | 运营人员分页查询待审记录并审核，`0` 待审、`1` 通过、`2` 驳回，仅待审项可处理；驳回时填写 `auditRemark`。 |
| `GET /product-review/{id}`、`POST /product-review/product/{productId}` | 买家可查本人或已通过的评价。按商品分页只展示已通过的评价。 |
| `POST` / `DELETE /product-review/{id}/like` | 对通过审核的评价点赞、取消，返回更新后的总数；同一买家重复调用幂等。 |

[Mall.ps1](../scripts/acceptance/Mall.ps1) 验证买家下单和履约，[MallAdmin.ps1](../scripts/acceptance/MallAdmin.ps1) 验证员工端及分账。仅模拟支付，不连接真实支付或物流服务。服务已运行时可执行 `pwsh -NoProfile -File ./scripts/Test-All.ps1 -Module Mall` 或 `pwsh -NoProfile -File ./scripts/Test-All.ps1 -Module 'ERP,Inventory'` 单独复查。

## Chronos 4.3 业务闭环查询

- `GET /erp/qms/trace/{code}` (`erp:qms:view`) 按检验号、工单号、批号、采购行或采购单号返回 `inspections,dispositions,receipts,jobs,movements,links,state`。
- `GET /erp/mfg/trace/{jobId}` (`erp:mfg:jobs`) 返回 `job,inspections,reports,movements,charges,costs,vouchers,links,pendingSources,state`。
- `GET /erp/accounting/sources/production/{jobId}` 允许 `erp:accounting:cost` 或 `erp:mfg:jobs`，返回同一工单的财务来源证据。
- 验收网关同时提供 `/api/v1/erp/qms/trace/{code}`、`/api/v1/erp/mfg/trace/{jobId}` 和 `/api/v1/erp/accounting/sources/production/{jobId}` 版本化入口；它们映射到相同的只读查询，旧 `/api/erp/...` 入口保持兼容。
- 工作台接口保留旧的 `quality/jobs/...` 标量，并按权限增加 `qualitySummary,costSummary,traceSummary,qualityItems,costItems,workItems`。

追溯接口只使用已持久化的业务编号和外键，不做模糊匹配；没有对应权限时不返回该域的聚合项。
