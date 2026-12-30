# 商城运营

联调环境使用 `/#/mall/operations`。`mallops` 可维护商品、处理订单、售后和评价，`manager` 只读，`admin` 可操作全部功能。普通业务员和商城买家无权访问。买家仍通过原商城接口下单、模拟支付、收货和评价。

V021 仅在初次迁移且专用标识未被占用时创建 `DEMO-P16-` 示例：示例分类、两种手账规格、四笔实付订单、两条评价、一笔换货。示例顾客已停用。示例参与统计，可通过订单号识别；测试会使用独立前缀。

## 操作路径

1. **商品与规格**：建立分类和商品，再新增带规格属性的 SKU。启用规格中仅一个为默认，商品售价跟随默认规格，库存合计仅统计启用项。勾选规格批量调价、增减库存或设置余额，整批出错时全部回滚。停用分类或下架商品后买家不可购买。
2. **订单履约**：按订单号、商品或 SKU 搜索，打开订单详情检查实付、时间线和运单。待发货订单需填写承运商和运单号。买家下单时已扣减商城库存，首次发货不重复扣减。旧管理员发货接口没有运单信息，详情明确显示未登记。
3. **售后处理**：从已付款订单登记售后。每单一个 SKU，整单处理；驳回后可重新申请。退货退款和换货均需先审核、验收；确认可重新销售的退件后整单入商城库，换货补发登记运单再扣减库存。已发货仅退款不入库；未发货限全额退款，登记后释放预占。待处理或已退款的未发货订单不可发货。退款只登记凭证，不向外部机构发起支付。订单原始实付和支付时间保留，售后状态单独记录。
4. **评价管理**：按状态、内容或差评（≤ 2 分）筛选。通过后可回复一次，买家能看到商家回复；驳回需填写原因。
5. **库存对账**：只比较当前生效的 SKU 映射，差异 = 商城 SKU 余额 − ERP 对应仓可用量，无仓位行按 0。具备 ERP 库存查看权限时可带商品、目标仓进入补货计划。对账不写库存。
6. **经营分析**：按支付日统计最近 7、30 或 90 天的实付金额、实付订单、客单价和商品排名；退款率按其中已登记退款的订单数计算。发货效率从支付到首次发货，24 小时占比分母为已发货订单。评分与差评按提交日期，包含待审和已审核评价。

## 接口与验收

后台接口使用 `/mall/admin` 前缀及后台 `token`。所有接口要求 `mall:operations:view`，写操作还需对应动作权限。分页参数 `current`、`size`（1–100）、`keyword`、`status`，返回 `records` 和 `total`。

| 接口 | 用途 |
| --- | --- |
| `GET /summary`、`GET /analytics?days=30` | 工作台待办、经营分析 |
| `GET /categories`、`POST /categories[/{id}]` | 分类查询、新增与维护 |
| `GET /products`、`PUT /products/{id}`、`GET /products/{id}/skus` | 含下架商品、停用规格；写要求 `mall:catalog:edit`，创建商品、维护 SKU 复用原 `/mall/product` 和 `/mall/product-sku` |
| `GET /orders`、`GET /orders/{id}`、`POST /orders/{id}/ship` | 分页、订单详情及运单；`mall:order:ship`，提交 `carrier`、`trackingNo` |
| `GET /returns`、`POST /orders/{id}/returns`、`POST /returns/{id}/{action}` | `mall:aftercare:manage`；类型 `REFUND/RETURN/EXCHANGE`，动作 `APPROVE/REJECT/RECEIVE/REPLACE/REFUND`，随动作提交 `memo`、运单或 `refundRef` |
| `GET /reviews`、`POST /reviews/{id}/reply` | `negative=true` 筛差评，`mall:review:manage` 回复；审核复用 `/mall/product-review/{id}/audit` |
| `GET /reconcile` | 按当前生效的映射对账，`status=1` 只看有差异 |

`scripts/acceptance/MallAdmin.ps1` 验证岗位隔离、真实订单、重复操作、运单、退款、换货、评价与分账；`storytelling-ui/tests/mall.mjs` 验证订单动态、规格库存批改、筛选、分析和只读角色。
