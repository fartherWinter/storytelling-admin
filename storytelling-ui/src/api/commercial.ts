import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { get, post } from './chronos'
export { get, post }

export const crm='/erp/crm', procurement='/erp/procurement', contracts='/erp/trade/contracts'
export type Slice<T>={records:T[];total:number;me:number;today:string}
export type Lead={id:string;ownerId:number|null;owner:string;company:string;source:string;contact:string;phone:string;
  stage:string;customerId?:number;expected:number;followOn?:string;overdue:number}
export type LeadDetail={owners:{id:number;name:string}[];matches:{id:number;name:string;code:string}[];
  contacts:{name:string;phone:string;job:string}[];history:{event:string;note:string;actor:string;followOn?:string;createdAt:string}[]}
export type Opportunity={id:string;customerName:string;customerId:number;contact:string;company:string}
export type Price={customerId:number;customerName:string;productId:number;productName:string;price:number;
  startsOn:string;endsOn:string;valid:number}
export type Quote=Price & {leadId:string;revision:number;stage:string;ownerId:number;warehouseId:number;
  warehouseName:string;quantity:number;total:number;note:string;createdAt:string}
export type Contract={id:string;contractNo:string;revision:number;ownerId:number;customerName:string;
  customerId:number;productName:string;deliveryOn:string;quantity:number;price:number;total:number;remaining:number;
  delivered:number;returned:number;posted:number;settled:number;overdue:number}
export type Credit={customerId:number;customerName:string;creditLimit:number|null;outstanding:number;committed:number;pending:number}
export type Terms={credit:Credit;orders:{id:string;orderNo:string;quantity:number;state:string;total:number;posted:number;settled:number}[];
  plan:{dueOn:string;amount:number;received:number;overdue:number}[]}
export type Rfq={id:string;rfqNo:string;ownerId:number;productName:string;warehouseName:string;quantity:number;
  remaining:number;neededOn:string;bids:number;cancelled:number}
export type Supplier={supplierId:number;supplierName:string;onTime:number;assessed:number}
export type Performance=Supplier & {supplierCode:string;orders:number;posted:number;received:number;returned:number}
export type Offer=Supplier & {price:number;taxRate:number;netPrice:number;deliveryOn:string;note:string}
export type Award={contractNo:string;orderId:string;orderNo:string;supplierName:string;quantity:number;productName:string;
  rfqNo:string;reason:string;price:number;state:string;total:number;posted:number;settled:number;deliveryOn:string;
  fulfilled:number;returned:number}
export type Comparison={requests:{id:string;owner:string;quantity:number;reason:string}[];bids:Offer[];awards:Award[]}
export const punctual=(item:Supplier)=>item.assessed?`${(100*item.onTime/item.assessed).toFixed(1)}%`:'—'

export function future(day:string,days:number) {
  const date=new Date(day+'T00:00:00Z')
  date.setUTCDate(date.getUTCDate()+days)
  return date.toISOString().slice(0,10)
}

// All writes keep the dialog open on failure. Repeated clicks share one action.
export function useAction(){
  const saving=ref(false)
  async function run(task:()=>Promise<void>,label?:string){
    if(saving.value)return
    saving.value=true
    try { await task(); if(label)ElMessage.success(label) }
    catch { /* request interceptor displays the business message */ }
    finally {saving.value=false}
  }
  return {saving,run}
}

export function csv(title:string,rows:(string|number)[][]){
  const cell=(item:string|number)=>{
    const s=String(item??'')
    return `"${/^\s*[=+@-]/.test(s)?"'":''}${s.replace(/"/g,'""')}"`
  }
  const blob=new Blob(['\uFEFF',rows.map(row=>row.map(cell).join(',')).join('\r\n')],{type:'text/csv;charset=utf-8'})
  const link=document.createElement('a')
  link.href=URL.createObjectURL(blob)
  link.download=title+'.csv'
  link.click()
  setTimeout(()=>URL.revokeObjectURL(link.href),1000)
}
