import type { Leg, Frame } from '@/api/chronos'
import type { Timeline } from './timeline.worker'

export function frameAt(index:Timeline, legs:Leg[], revision:number):Frame {
  // Start strictly before the selected document so its original legs remain available.
  const base = index.points[Math.max(0,Math.floor((revision-1)/index.stride))]
  const balances = { ...base.balances }
  const frame:Frame = { revision, balances, legs:[] }
  for (let i=base.end;i<legs.length && legs[i].revision<=revision;i++) {
    const leg = legs[i]
    balances[leg.warehouseId] = leg.after
    if (leg.revision===revision) frame.legs.push(leg)
  }
  return frame
}
