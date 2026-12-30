import request from '@/utils/request'

export const areas = {
  orders: '订单履约', returns: '售后处理', products: '商品与规格',
  reviews: '评价管理', reconcile: '库存对账', analytics: '经营分析'
}
export type Area = keyof typeof areas
export interface Page<T> { records: T[]; total: number }
export interface Summary { pendingShipment:number; pendingReview:number; pendingReturn:number; skuCount:number }
export interface Category { id:number; name:string; code:string; status:number; productCount:number }
export interface Product {
  id:number; name:string; code:string; status:number; unit:string; price:number; stock:number; skuCount:number
  categoryName:string; categoryId:number; categoryStatus:number; description:string
}
export interface Sku {
  id:number; name:string; code:string; status:number; attributes:string; isDefault:number; price:number; stock:number
}
export const kindLabels = { RETURN:'退货退款', REFUND:'仅退款', EXCHANGE:'换货' }
export const stateLabels = {
  PENDING:'待审核', RECEIVING:'待验收', REFUNDING:'待退款', REPLACING:'待补发',
  REJECTED:'已驳回', REFUNDED:'已退款', REPLACED:'已补发'
}
export const actions = {
  SHIP:'发货', OPEN:'登记售后', APPROVE:'通过审核', REJECT:'驳回售后', RECEIVE:'验收入库',
  REPLACE:'补发', REFUND:'登记退款', PASS:'通过评价', DECLINE:'驳回评价', REPLY:'回复评价'
}
export type Action = keyof typeof actions
export type Kind = keyof typeof kindLabels
export type CaseState = keyof typeof stateLabels
export const orderLabels = ['待付款','待发货','已发货','已收货','已取消']
export const reviewLabels = ['待审核','已通过','已驳回','已隐藏']
interface Item { id:number; orderNo:string; productName:string; createdAt:string; skuCode:string; skuName:string; quantity:number }
export interface Order extends Item {
  status:number; unitPrice:number; amount:number; paid:number|null; paidAt?:string; shippedAt?:string
  receivedAt?:string; caseId?:number; caseState?:CaseState; kind?:Kind; refund?:number
}
export interface Aftercare extends Item { orderId:number; kind:Kind; state:CaseState; reason:string; amount:number }
export interface Review {
  id:number; orderId:number; orderNo:string; productName:string; rating:number; content:string; status:number
  likes:number; reply?:string; remark?:string; createdAt:string
}
export interface Difference {
  id:number; skuCode:string; skuName:string; mallStock:number; productId:number; productCode:string; productName:string
  warehouseId:number; warehouseName:string; available:number; difference:number
}
interface Event {
  id:number; action:Action; kind?:Kind; caseId?:number; actor:number; memo?:string
  carrier?:string; trackingNo?:string; refundRef?:string; amount?:number; createdAt:string
}
export interface Detail { order:Order; events:Event[] }
export interface Analysis {
  start:string; end:string
  sales:{orders:number; revenue:number; average:number; refunds:number; refundOrders:number; shipped:number; minutes:number|null; shippedWithinDay:number}
  reviews:{total:number; rating:number|null; negative:number}
  daily:{day:string; orders:number; revenue:number}[]
  ranking:{id:number; name:string; quantity:number; amount:number}[]
}

export async function read<T>(resource:string, params?:object):Promise<T> {
  return (await request.get(`/mall/admin/${resource}`, {params})).data
}
export async function write(path:string, data:unknown, method:'post'|'put'='post', params?:object) {
  return (await request({url:`/mall/${path}`, method, data, params})).data
}
const money = new Intl.NumberFormat('zh-CN', { style:'currency', currency:'CNY' })
export const yuan = (value?:number|null) => value == null ? '—' : money.format(value)
export const stamp = (value?:string) => value ? value.slice(0,16).replace('T',' ') : '—'
