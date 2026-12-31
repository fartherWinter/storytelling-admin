export type Day = { day:number; net:number; cash:number|null; shortage:number; margin:number }
export type Result = {
  minimum:number|null; gap:number|null; shortage:number; delayed:number; margin:number
  days:Day[]; risks:string[]
}
export type Review = { day:number; partial:boolean; cash?:number; revenue:number; expected:Day }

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
