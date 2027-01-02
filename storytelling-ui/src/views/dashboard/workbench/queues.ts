import { get, reviewUrl, planningUrl, type Approval, type Page, type Position } from '@/api/chronos'
import { trade, tradeUrl, money, time, names, type Order, type Kind } from '@/api/trade'
import { read, stateLabels, kindLabels, type Review, type Order as ShopOrder, type Aftercare } from '@/api/mall'
import { getCustomerList } from '@/api/erp'
import { can } from '@/utils/permission'

export type Alert = Position & { quantity:number; lockedQuantity:number }
export type Task = {
  id:string; title:string; code:string; values:(string|number)[]; info?:Record<string,string|number>
  url?:string; action?:string; alert?:Alert; trend?:Daily[]
}
export type Queue = {
  key:string; title:string; url:string; hint:string; columns:string[]
  placeholder?:string; size:number; amount?:boolean
  load:(p:Query)=>Promise<Page<Task>>
}
type Query = {keyword:string; current:number; size:number; targetId?:number}
export type Daily = {dayLabel:string; sales:number; purchases:number}
type Activity = {day:string; warehouse:string; incoming:number; outgoing:number; net:number; movements:number}
type Customer = {customerId:number; customerName:string; customerCode:string; contactPerson:string; contactPhone:string; status:number}

function page<T>({total,records}:Page<T>, convert:(item:T)=>Task):Page<Task> {
  return {total,records:records.map(convert)}
}
function local<T>(records:T[], {current,size}:Query, convert:(item:T)=>Task) {
  return page({total:records.length,records:records.slice((current-1)*size,current*size)},convert)
}
export const inventory:Queue = {
  key:'alerts', title:'库存预警', url:'/erp/inventory', hint:'按可用量与预警区间比较',
  columns:['商品','仓库','可用量','预警区间','状态'], size:5, placeholder:'搜索商品名称或编码',
  async load(p) {
    return page(await get<Page<Alert>>(`${planningUrl}/alerts`,p), a=>({
      id:`${a.productId}-${a.warehouseId}`, title:a.productName, code:a.productCode, alert:a,
      values:[a.warehouseName,a.available,`${a.minStock} – ${a.maxStock}`,a.level==='HIGH'?'高库存':a.available?'低库存':'缺货']
    }))
  }
}

function orders(kind:Kind, review=false):Queue {
  const purchase=kind==='PURCHASE', state=review?'REVIEW':'OPEN'
  const url=`/trade/${purchase?'purchases':'sales'}?state=${state}`
  return {
    key:(purchase?'purchase':'sales')+(review?'Review':'Open'),
    title:review?(purchase?'采购待审':'销售待审'):(purchase?'待收货':'待发货'), url, size:20,
    hint:review?'待我审核的单据':'已通过审核，尚未全部履约', placeholder:'搜索单号、往来单位或商品',
    columns:[purchase?'供应商':'客户','交货日','剩余数量','状态'],
    async load(p) {
      return page(await trade.orders(kind,{...p,state}),o=>({
        id:o.id,title:o.partnerName,code:o.orderNo,values:[o.deliveryOn,o.remaining,names[o.state]],
        info:{制单人:o.owner,交货日:o.deliveryOn,单据金额:money(o.total),已履约净额:money(o.posted),说明:o.reason},
        url:`${url}&orderId=${o.id}`,action:review?'审核单据':'查看单据'
      }))
    }
  }
}
function accounts(key:string,title:string,state:string):Queue {
  const url=`/trade/settlements?state=${state}`
  return {
    key,title,url,size:20,amount:key!=='overdue',columns:['往来单位','到期日','未结金额','逾期'],
    hint:'按实际收发及退货核算，含待退货款',placeholder:'搜索单号、往来单位或商品',
    async load(p){
      return page(await get<Page<Order>>(`${tradeUrl}/settlements`,{...p,state}),o=>({
        id:o.id,title:o.partnerName,code:o.orderNo,values:[o.dueOn,money(Math.abs(o.posted-o.settled)),`${o.overdueDays} 天`],
        info:{业务:o.kind==='SALE'?'销售':'采购',到期日:o.dueOn,净发生额:money(o.posted),已核销:money(o.settled),
          [o.posted<o.settled?'待退款':'未结款']:money(Math.abs(o.posted-o.settled))},
        url:`${url}&orderId=${o.id}`,action:'查看往来明细'
      }))
    }
  }
}
function transfers(review=false):Queue {
  const url=review?'/workflow/transfers?scope=pending':'/erp/chronos?tab=plans&state=APPROVED'
  return {
    key:review?'approval':'execute',title:review?'调拨待审':'待执行调拨',url,size:5,
    hint:review?'等待我复核的调拨申请':'仅显示本人已获批的申请',placeholder:'搜索商品或业务编号',
    columns:['商品','调出仓','调入仓','数量'],
    async load(p){
      return page(await get<Page<Approval>>(review?`${reviewUrl}/queue`:'/erp/workbench/transfers',
        review?{...p,scope:'pending'}:{...p,state:'APPROVED'}),({plan,comment})=>({
        id:plan.id,title:plan.productName,code:plan.request.businessNo,values:[plan.source,plan.target,plan.request.quantity],
        info:{调拨方向:`${plan.source} → ${plan.target}`,数量:plan.request.quantity,库存版本:`V${plan.request.revision}`,
          创建时间:time(plan.createdAt),申请原因:plan.request.reason,审核意见:comment||'—'},
        url:`${url}&keyword=${encodeURIComponent(plan.request.businessNo)}`,action:review?'复核调拨':'查看并执行'
      }))
    }
  }
}
function shop(key:string,title:string,tab:string,status:string):Queue {
  const url=`/mall/operations?tab=${tab}&status=${status}`
  return {
    key,title,url,size:5,columns:['商品','登记时间','明细','进度'],hint:'商城订单与仓库分账记录',placeholder:'搜索商品或单号',
    async load(p){
      return page(await read<Page<Review|Aftercare|ShopOrder>>(tab,{...p,status}),o=>{
        const detail = 'rating' in o ? `${o.rating} 星` : `${o.quantity} 件`
        const progress = 'state' in o ? stateLabels[o.state] : 'rating' in o ? '待审核':'待发货'
        return {id:String(o.id),title:o.productName,code:o.orderNo,values:[time(o.createdAt),detail,progress],
          info:{登记时间:time(o.createdAt),进度:progress,明细:detail,内容:'rating' in o?o.content:
            'state' in o?`${kindLabels[o.kind]} · ${o.reason}`:`${o.skuName} · ${money(o.amount)}`},
          url:`${url}&keyword=${encodeURIComponent(o.orderNo)}`,action:'进入商城处理'}
      })
    }
  }
}
const requests:Queue = {
  key:'requests',title:'采购需求',url:'/trade/purchases?state=REQUEST',columns:['商品','仓库','数量','提交人'],
  hint:'尚未转为采购单的需求',size:5,
  async load(p){return local(await trade.requests(),p,r=>({
    id:r.id,title:r.productName,code:time(r.createdAt),values:[r.warehouseName,r.quantity,r.owner],
    info:{需求仓库:r.warehouseName,数量:r.quantity,提交人:r.owner,原因:r.reason},url:requests.url,action:'处理采购需求'
  }))}
}
const customers:Queue = {
  key:'customers',title:'客户跟进',url:'/erp/customer',columns:['客户','联系人','电话','状态'],
  hint:'客户档案和跟进记录',placeholder:'搜索客户名称',size:5,
  async load(p){
    const result:Page<Customer>=(await getCustomerList({current:p.current,size:p.size,customerName:p.keyword})).data
    return page(result,r=>({
      id:String(r.customerId),title:r.customerName,code:r.customerCode,
      values:[r.contactPerson||'—',r.contactPhone||'—',Number(r.status)===1?'正常':'停用'],
      info:{联系人:r.contactPerson||'—',电话:r.contactPhone||'—'},url:`/erp/customer?follow=${r.customerId}`,action:'查看跟进'
    }))
  }
}
export const activity:Queue = {
  key:'trend',title:'近七日净销售',url:'/report/center',columns:['业务日期','净销售额','净采购额'],
  amount:true,hint:'按实际收发金额统计，已扣除退货',size:7,
  async load(p) {
    const rows=await get<Daily[]>('/erp/workbench/activity')
    return local(rows,p,d=>({
      id:d.dayLabel,title:d.dayLabel,code:'',values:[money(d.sales),money(d.purchases)],trend:rows,
      info:{当日净销售:money(d.sales),当日净采购:money(d.purchases),
        七日净销售:money(rows.reduce((n,r)=>n+Number(r.sales),0)),七日净采购:money(rows.reduce((n,r)=>n+Number(r.purchases),0))},
      url:activity.url,action:'查看经营报表'
    }))
  }
}
const reports:Queue = {
  key:'reports',title:'近 30 天仓库动向',url:'/report/center',columns:['仓库','增加','减少','净变化','笔数'],
  hint:'按入账日汇总，含仓间调拨',size:8,
  async load(p){
    const path='/report/api/inventory-activity'
    const [rows,pending]=await Promise.all([get<Activity[]>(path),get<number>(`${path}/pending`)])
    return local(rows,p,r=>({
      id:`${r.day}-${r.warehouse}`,title:r.warehouse,code:r.day,values:[r.incoming,r.outgoing,r.net,r.movements],
      info:{入账日:r.day,库存增加:r.incoming,库存减少:r.outgoing,净变动:r.net,全部待同步单据:pending},
      url:reports.url,action:'查看报表'
    }))
  }
}
const desk:Queue = {
  key:'desk',title:'岗位待办',url:'/desk/inbox',hint:'按当前账号可办理的事项汇总',columns:['事项','数量','处理入口'],size:10,
  async load(p){
    const data=await get<Record<string,any>>('/erp/workbench/queues')
    const labels:Record<string,[string,string,string]>={
      unread:['未读消息','单据与消息','/desk/inbox?tab=alerts'],picking:['待发运预留','预留与拣货','/wms/picking'],
      quality:['待检验','检验与追溯','/qms/inspections'],jobs:can('erp:mfg:plan')?['未完工计划','生产计划','/mfg/plans']:['未完工计划','车间工单','/mfg/jobs'],
      repairs:['维修中','设备与维保','/maintenance/devices'],expenses:['待审核工时与费用','工时与费用','/projects/charges'],
      qualityPending:['质量待处理','检验与追溯','/qms/inspections'],
      qualityQuarantine:['质量隔离','检验与追溯','/qms/inspections?state=QUARANTINE'],
      costPendingInventory:['库存成本待同步','存货成本与毛利','/accounting/cost'],
      costPendingCash:['收付来源待同步','来源核对','/trade/settlements'],
      costPendingJobs:['完工成本待同步','存货成本与毛利','/accounting/cost'],
      costMismatches:['成本来源异常','来源核对','/trade/settlements'],
      traceUnresolved:['未闭环追溯','检验与追溯','/qms/inspections']
    }
    const values:Record<string,number>={
      ...Object.fromEntries(Object.entries(data).filter(([,v])=>typeof v==='number'))
    }
    const add=(key:string,value:unknown)=>{if(value!=null)values[key]=Number(value)}
    add('qualityPending',data.qualitySummary?.pending)
    add('qualityQuarantine',data.qualitySummary?.quarantine)
    add('costPendingInventory',data.costSummary?.pendingInventory)
    add('costPendingCash',data.costSummary?.pendingCash)
    add('costPendingJobs',data.costSummary?.pendingJobs)
    add('costMismatches',data.costSummary?.mismatches)
    add('traceUnresolved',data.traceSummary?.unresolved)
    const records=Object.keys(values).filter(k=>labels[k]).map(id=>{
      const [title,action,url]=labels[id]
      return {id,title,code:'',values:[values[id],action],info:{当前数量:values[id]},action,url}
    })
    return local(records,p,r=>r)
  }
}
export function queues():Queue[] {
  if(import.meta.env.VITE_FULL_STACK!=='true')return []
  const finance=[accounts('receivable','应收账款','RECEIVABLE'),accounts('payable','应付账款','PAYABLE'),accounts('overdue','逾期未结','OVERDUE')]
  const purchase=can('erp:purchase:list'),sale=can('erp:sales:list'),review=can('erp:trade:review')
  const result:Queue[]=[]
  const trading=purchase&&sale,accountsVisible=can('erp:settlement:list')
  if(trading && accountsVisible && !can('erp:inventory:adjust'))result.push(activity)
  if(can('erp:inventory:list'))result.push(inventory)
  if(can('erp:inventory:transfer'))result.push(transfers())
  if(can('workflow:transfer:review'))result.push(transfers(true))
  if(review && purchase)result.push(orders('PURCHASE',true))
  if(review && sale)result.push(orders('SALE',true))
  if(accountsVisible)result.push(...finance)
  if(purchase && can('erp:trade:edit'))result.push(requests)
  if(purchase)result.push(orders('PURCHASE'))
  if(sale)result.push(orders('SALE'))
  if(can('erp:customer:list'))result.push(customers)
  if(can('mall:operations:view'))result.push(shop('pendingShipment','商城待发货','orders','1'),shop('pendingReturn','待处理售后','returns','OPEN'),shop('pendingReview','评价待审','reviews','0'))
  if(trading && accountsVisible)result.push(activity)
  if(can('report:center:view'))result.push(reports)
  if(can('erp:desk:view'))result.push(desk)
  return [...new Map(result.map(q=>[q.key,q])).values()]
}
