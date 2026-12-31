import { get, post } from './chronos'

export type Kind = 'PURCHASE' | 'SALE'
export type TradeLine = {
  id:number; productId:number; warehouseId:number; productCode:string; productName:string; unit:string
  warehouseName:string; price:number; quantity:number; fulfilled:number; returned:number
}
export type Order = {
  id:string; orderNo:string; kind:Kind; revision:number; state:string; ownerId:number; owner:string
  partnerId:number; partnerName:string; deliveryOn:string; dueOn:string; total:number; posted:number
  settled:number; reason:string; createdAt:string; remaining:number; closeNote?:string; overdueDays:number
}
export type OrderPage = { records:Order[]; total:number }
export type PurchaseRequest = Pick<TradeLine,'productId'|'warehouseId'|'productName'|'warehouseName'|'quantity'> &
  { id:string; owner:string; createdAt:string; reason:string }
export type Movement = { businessNo:string; originalNo?:string; lineId:number; productName:string; warehouseName:string
  quantity:number; amount:number; returnable:number; actor:string; createdAt:string; note:string }
export type Review = { revision:number; state:string; reviewer?:string; comment?:string; submittedAt:string; decidedAt?:string; snapshot:string }
export type AccountEntry = { id:string; eventType:string; createdAt:string; actor:string; amount:number; note:string }
export type History = { stats:{ orders:number; net:number; onTime:number; assessed:number }
  lines:(Pick<Order,'id'|'orderNo'|'state'|'deliveryOn'> & Pick<TradeLine,'productName'|'productCode'|'price'|'fulfilled'|'returned'>)[] }
export type Detail = { order:Order; mine:boolean; lines:TradeLine[]; movements:Movement[]; reviews:Review[]
  history:History; entries?:AccountEntry[]; followups?:{ content:string; person:string; atTime:string }[] }
export type Choice = { id:number; name:string; code:string; purchasePrice:number; salePrice:number }
export type Options = { products:Choice[]; warehouses:{id:number;name:string}[]; partners?:Choice[]; today:string }
export const tradeUrl = '/erp/trade'
export const names:Record<string,string> = {
  DRAFT:'草稿', SUBMITTED:'待同步', PENDING:'待审核', REJECTED:'已驳回', APPROVED:'待履约', PARTIAL:'部分履约',
  COMPLETED:'已履约', CLOSED:'已关闭', OPEN:'待履约与部分履约', REQUEST:'采购需求'
}
export const orderUrl = (kind:Kind) => `${tradeUrl}/${kind}/orders`
export const money = (amount:number) => `¥${Number(amount).toLocaleString('zh-CN',{minimumFractionDigits:2,maximumFractionDigits:2})}`
export const time = (value?:string) => value?.replace('T',' ').slice(0,16) || '—'
export const formatDate = (value:string) => value?.slice(0,10) || '—'
export const trade = {
  get, post,
  details:(kind:Kind,id:string) => get<Detail>(`${orderUrl(kind)}/${id}`,undefined,true),
  options:(kind:Kind,params:object) => get<Options>(`${tradeUrl}/${kind}/options`,params),
  orders:(kind:Kind,params:object,inline=false) => get<OrderPage>(orderUrl(kind),params,inline),
  requests:(inline=false) => get<PurchaseRequest[]>(`${tradeUrl}/requests`,undefined,inline)
}
