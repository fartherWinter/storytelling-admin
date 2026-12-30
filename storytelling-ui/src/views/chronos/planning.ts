import type { Day, Origin } from '@/api/chronos'
import { dateAt } from './demand'

export const fields = ['sourceIn','sourceDemand','targetIn','targetDemand'] as const
export const blankWeek = () => Array.from({length:7},()=>({sourceIn:0,targetIn:0,sourceDemand:0,targetDemand:0}))
export const copyWeek = (days:Day[]) => days.map(d=>({...d}))
export const amounts = (text:string) => text.trim() ? [...new Set(text.trim().split(/[,，\s]+/).map(Number))] : []
export const cost = (quantity:number,fee?:number) =>
  fee == null ? '—' : `¥${(Math.round(fee*100)*quantity/100).toLocaleString('zh-CN',{minimumFractionDigits:2,maximumFractionDigits:2})}`
export const sourceLabel = (o?:Origin) => o ? `${{ONLINE:'商城实付',FILE:'文件导入',SAMPLE:'演示样例'}[o.kind]} ${o.skuCode} · ${dateAt(o.cutoff,-7)} 至 ${dateAt(o.cutoff,-1)} · 原值 ${o.original.join('、')} 件` : '手填需求'

export function inputProblem(days:Day[],choices:number[],fee?:number) {
  if(days.some(d=>fields.some(k=>!Number.isInteger(d[k])||d[k]<0||d[k]>2147483647))) return '七天的收发数量须为非负整数'
  if(choices.length>8||choices.some(q=>!Number.isInteger(q)||q<=0||q>2147483647)) return '调拨量最多 8 个正整数，用逗号分隔'
  if(fee!=null && (!Number.isFinite(fee) || fee<0 || fee>9999999999.99 || !/^\d+(\.\d{1,2})?$/.test(String(fee)))) return '单位费用须为非负金额，最多两位小数'
  return ''
}

/** The suggested candidates cover peak unmet demand; the Java forecast still ranks both warehouses. */
export function candidates(days:Day[],source:number,target:number) {
  let deficit=0,peak=0
  for(const d of days) {
    deficit+=d.targetDemand-d.targetIn
    peak=Math.max(peak,deficit-target)
  }
  const q=Math.min(source,peak)
  return [...new Set([Math.floor(q*.8),q,Math.min(source,Math.ceil(q*1.2))])].filter(n=>n>0)
}
