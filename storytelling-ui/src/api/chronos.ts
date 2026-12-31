import request from '@/utils/request'

export type Warehouse = { id:number; warehouseCode:string; warehouseName:string }
export const stockActions:Record<number,string> = {1:'入库',2:'出库',3:'调拨',4:'盘点',7:'调整',8:'预留',9:'释放'}
export type Product = { productId:number; productCode:string; productName:string; unit?:string }
export type Day = { sourceDemand:number; targetDemand:number; sourceIn:number; targetIn:number }
export type Leg = {
  revision:number; businessNo:string; at:string; action:number; warehouseId:number; warehouseName:string
  before:number; delta:number; after:number; operator:string; reason:string
}
export type Frame = { revision:number; legs:Leg[]; balances:Record<number,number> }
export type Result = { quantity:number; shortage:number; points:{ day:number; source:number; target:number; shortage:number }[] }
export type Branch = { id:string; result:Result }
export type Actual = {
  date:string; partial:boolean; source:number; target:number; sourceGap:number; targetGap:number; movements:Leg[]
}
export type Input = { productId:number; revision:number; assumptions:{ sourceId:number; targetId:number; days:Day[] } }
export type Comparison = { id:string; input:Input; latest:number; branches:Branch[] }
export type Draft = { businessNo:string; productId:number; warehouseId:number; targetWarehouseId:number; revision:number; quantity:number; reason:string; branchId?:string }
export type Evidence = { scenarioId:string; name:string; source:string; noTransfer:number; selected:number; delayed?:number; growth?:number; fee?:number }
export type Plan = { id:string; state:string; productName:string; source:string; target:string; createdAt:string; request:Draft; evidence?:Evidence }
export type Approval = { id:string; applicant:string; state:string; plan:Plan; reviewer?:string; comment?:string }
export type Page<T> = { records:T[]; total:number }
export type Origin = { kind:'ONLINE'|'FILE'|'SAMPLE'; skuCode:string; mappingId?:number; cutoff:string; original:number[] }
export type PlanningRun = {
  name:string; runKey:string; mode:'SINGLE'|'PRESSURE'|'BATCH'; input:Input; amounts:number[]
  unitFee?:number; origin?:Origin; schedule?:Day[]
}
export type Detail = {
  run?:PlanningRun; baseline:Comparison; stress:Comparison[]; productCode:string; productName:string
  sourceAvailable:number; targetAvailable:number; planId?:string; adoptedBranch?:string
}
export type Position = Product & {
  warehouseId:number; warehouseName:string; minStock:number; maxStock:number; available:number
  sourceAvailable:number; missing:boolean; revision:number; level:'NORMAL'|'LOW'|'HIGH'
}
export const planningUrl = '/erp/planning'
export const labels:Record<string,string> = { DRAFT:'草稿', SUBMITTED:'待同步', PENDING:'待审批', REJECTED:'已驳回', APPROVED:'待执行', EXECUTED:'已执行', STALE:'已失效' }
export const reviewUrl = '/workflow/transfer-approvals'
export const planUrl = '/erp/transfer-plans'
export async function get<T>(url:string, params?:object, inlineError=false):Promise<T> {
  const options={params,inlineError}
  return (await request.get(url, options)).data
}
export async function post<T>(url:string, data:object = {}):Promise<T> {
  return (await request.post(url, data)).data
}
