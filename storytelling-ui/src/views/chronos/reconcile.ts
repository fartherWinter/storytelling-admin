import type { Actual, Frame, Input, Result, Warehouse } from '@/api/chronos'

export function reconcile(days:Actual[], result:Result, frame:Frame, spec:Input['assumptions'], warehouses:Warehouse[]) {
  const sides = [
    { key:'source', gap:'sourceGap', id:spec.sourceId },
    { key:'target', gap:'targetGap', id:spec.targetId }
  ] as const

  return days.map((day, i) => ({
    date:day.date, partial:day.partial,
    rows:sides.map(({ key, gap, id }) => {
      const movements = day.movements.filter(leg => leg.warehouseId === id)
      const totals = new Map<number, number>()
      for (const leg of movements) totals.set(leg.action, (totals.get(leg.action) ?? 0) + leg.delta)
      const forecast = result.points[i][key]
      // 未满足的需求不会扣库存，因此用相邻预测结余计算净变动。
      const opening = result.points[i - 1]?.[key] ?? frame.balances[id] ?? 0
      return {
        id, name:warehouses.find(w => w.id === id)?.warehouseName ?? `仓库 ${id}`,
        forecast, actual:day[key], gap:day[gap], previousGap:days[i - 1]?.[gap] ?? 0,
        expectedChange:forecast - opening,
        actualChange:movements.reduce((sum, leg) => sum + leg.delta, 0),
        totals:[...totals], movements
      }
    })
  }))
}
