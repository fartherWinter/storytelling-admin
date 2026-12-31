export type Day = { day:number; net:number; cash:number|null; shortage:number; margin:number }
export type Result = {
  minimum:number|null; gap:number|null; shortage:number; delayed:number; margin:number
  days:Day[]; risks:string[]
}
export type Execution = {
  document:string;kind:'MAKE'|'SALE'|'PURCHASE';key:string;product?:string;warehouse?:string;due:string
  required:number;expected:number;stress:number;actual?:number;difference?:number;amount?:number;last?:string
  status:string;currentState?:string;stage?:number
  links:{product:string;request?:string;child?:string;orderId?:string;number?:string;state?:string;received?:number}[]
}
export type Review = { day:number; partial:boolean; cash?:number; cashDifference?:number;revenue:number; expected:Day
  from:string;until:string;asOf:string;execution:Execution[] }
export type Reviewed = Execution & {capacityEnd?:string;jointEnd?:string;daysLate?:number;reason?:string}
export type ScenarioName='baseline'|'stress'
export type Gap={
  day:number;date:string;due:string;document:string;kind:'SALE'|'NEED';key:string
  source?:{id:string;product:string;code:string;warehouse:string;issued:number;purchase?:string;child?:string}
  required:number;available:number;held:number;allocated:number;shortage:number
  arrivals:{document:string;date:string;quantity:number}[]
}
export function verifyGaps(result:Result,rows:Gap[]){
  const risks=[...new Set(rows.map(row=>row.document))]
  const daily=Array(result.days.length).fill(0)
  for(const row of rows)daily[row.day-1]+=row.shortage
  if(risks.length!==result.delayed||result.risks.some((id,i)=>id!==risks[i])||
    result.days.some((day,i)=>day.shortage-(result.days[i-1]?.shortage??0)!==daily[i]))return
  return {...result,risks}
}

export function cashDifference(actual:number|null|undefined, expected:number|null) {
  if (actual == null || expected == null) return null
  return (Math.round(actual * 100) - Math.round(expected * 100)) / 100
}

export function forecast(result:Result, label:'基线'|'压力情景') {
  const days = result.days.map((d,i) => ({
    ...d, added:d.shortage - (result.days[i-1]?.shortage ?? 0), negative:d.cash != null && d.cash < 0
  }))
  // 服务端最低余额包含期初，首日回款可能在日末前填平缺口。
  const opening = cashDifference(days[0].cash, days[0].net)
  const firstNegative = opening == null ? null : opening < 0 ? 0 : days.find(d => d.negative)?.day
  const firstShortage = days.find(d => d.added > 0)?.day
  return { label, days, firstNegative, firstShortage, result }
}

export function compareRisks(base:Result, stress?:Result) {
  const left = new Set(base.risks), right = new Set(stress?.risks)
  const partialBase = base.delayed > left.size
  const partialStress = stress && stress.delayed > right.size
  return [...new Set([...left, ...right])].map(code => {
    let status = '基线'
    if (stress) {
      if (left.has(code) && right.has(code)) status = '两者共有'
      else if (left.has(code)) status = partialStress ? '压力待核实' : '仅基线'
      else status = partialBase ? '基线待核实' : '仅压力'
    }
    return { code, status, sale:code.startsWith('XS') }
  })
}

export function forecastCsv(series:ReturnType<typeof forecast>[], id?:string) {
  const header = '来源,情景,第几天,当日净收支(元),日末现金余额(元),新增缺料(件),累计缺料(件),累计毛利(元)'
  const rows = series.flatMap(s => s.days.map(d => [
    id ?? '当前基线', s.label, d.day, d.net, d.cash, d.added, d.shortage, d.margin
  ].join(',')))
  return [header, ...rows].join('\r\n')
}

export function reviewCsv(review:Review,rows:Reviewed[],scheduleAt?:string){
  const header='快照时点,实际截止,现场取数,业务单号,类型,商品,仓库,原交期,待履约量,同期基线,同期压力,同期实际,实际减基线,状态,实际净收发金额,末次事件,试排取数,仅产能完工,联合完工,交期差天数,阻塞,关联需求或子计划'
  const time=[review.from,review.until,review.asOf]
  const variance=cashDifference(review.cash,review.expected.cash)
  const cash=[...time,'','现金（元）','','','','',review.expected.cash?.toFixed(2),'',review.cash?.toFixed(2),
    variance?.toFixed(2),variance==null?'未开账':review.partial?'进行中':'已结束','','','','','','','','']
  const lines=rows.map(r=>[...time,r.document,r.kind==='MAKE'?'放行':r.kind==='SALE'?'净发货':'净入库',
    r.product,r.warehouse,r.due,r.required,r.expected,r.stress,r.actual,r.difference,r.status,r.amount?.toFixed(2),r.last,
    r.kind==='MAKE'?scheduleAt:'',r.capacityEnd,r.jointEnd,r.daysLate,r.reason,
    r.links?.map(l=>[l.request||l.child,l.number].filter(Boolean).join(' → ')).join('；')])
  const field=(v:unknown)=>typeof v==='string'&&/[",\r\n]/.test(v)?`"${v.replaceAll('"','""')}"`:v
  return [header,...[cash,...lines].map(values=>values.map(field).join(','))].join('\r\n')
}
