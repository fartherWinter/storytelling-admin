type Score = {
  start:string; historyWeeks:1|4; absoluteError:number; bias:number; shortage:number; remaining:number
}
export type Snapshot = {
  source:'sample'|'mall'; skuCode:string; productCode:string; warehouseCode:string; unit:'件'
  effectiveFrom:string; completeFrom:string; cutoff:string; sales:number[]; scores:Score[]; mappingId?:number
}

export function dateAt(cutoff:string, offset:number) {
  return new Date(Date.parse(cutoff)+offset*86400000).toISOString().slice(0,10)
}

export function readSnapshot(text:string):Snapshot {
  const data:Snapshot = JSON.parse(text)
  const date = (s:string)=>typeof s==='string' && /^\d{4}-\d{2}-\d{2}$/.test(s) && dateAt(s,0)===s
  const code = (s:string)=>typeof s==='string' && /^[A-Za-z0-9._:-]{1,100}$/.test(s)
  if (!['sample','mall'].includes(data.source) || data.unit!=='件' ||
      ![data.skuCode,data.productCode,data.warehouseCode].every(code) ||
      ![data.effectiveFrom,data.completeFrom,data.cutoff].every(date) ||
      !Array.isArray(data.sales) || data.sales.length!==56 ||
      !data.sales.every((n,i)=>Number.isInteger(n) && n>=-1 && n<=2147483647 &&
        (n===-1 || (dateAt(data.cutoff,i-56)>=data.effectiveFrom && dateAt(data.cutoff,i-56)>=data.completeFrom)))) {
    throw new Error('Invalid demand series')
  }
  const expected = new Set<string>()
  for (let i=28;i<56;i+=7) {
    if (data.sales.slice(i-28,i+7).includes(-1)) continue
    for (const history of [1,4]) expected.add(`${dateAt(data.cutoff,i-56)}:${history}`)
  }
  if (!Array.isArray(data.scores) || !data.scores.every(row=>
    date(row.start) && [1,4].includes(row.historyWeeks) && expected.delete(`${row.start}:${row.historyWeeks}`) &&
    [row.absoluteError,row.bias,row.shortage,row.remaining].every(Number.isSafeInteger) &&
    row.absoluteError>=Math.abs(row.bias) && row.shortage>=0 && row.remaining>=0
  ) || expected.size) throw new Error('Invalid backtest pairs')
  return data
}

export function summarize(snapshot:Snapshot) {
  const pairs = snapshot.scores.length/2
  const rows = [1,4].map(history=>{
    const weeks = snapshot.scores.filter(s=>s.historyWeeks===history)
    const total = (key:'absoluteError'|'bias'|'shortage'|'remaining')=>weeks.reduce((n,w)=>n+w[key],0)
    return { label:history===1?'上周同日':'四周均值', error:total('absoluteError'),
      bias:total('bias'), shortage:total('shortage'), remaining:total('remaining') }
  })
  const [base,avg] = rows
  const reason = pairs<4 ? '有效窗口不足四周' : !base.error ? '上周同日误差已为零' :
    avg.error*10>base.error*9 ? '平均误差降幅不足 10%' :
    avg.shortage>base.shortage ? '模拟缺货增加' : ''
  const regressions = snapshot.scores.filter(s=>s.historyWeeks===4 &&
    s.shortage>snapshot.scores.find(b=>b.start===s.start && b.historyWeeks===1)!.shortage)
  return { pairs, rows, reason, regressions }
}
