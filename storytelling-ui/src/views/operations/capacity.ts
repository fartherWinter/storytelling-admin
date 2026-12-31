export type Job = {
  id:string; bom_id:string; product_name:string; qty:number; state:string; stage:number
  due:string; created_at:string
}
type Center = {id:string; name:string; capacity:number}
type Step = {bom_id:string; center_id:string; seq:number; title:string; minutes:number}
export type Routing = {centers:Center[]; steps:Step[]}
type Allocation = {id:string; product:string; title:string; seq:number; minutes:number}
type Load = {day:number; center:string; capacity:number; used:number; entries:Allocation[]}

export function schedule(jobs:Job[], routing:Routing, percent:number) {
  const centers = new Map(routing.centers.map(c => [c.id,c]))
  const routes = new Map<string,Step[]>()
  // 工艺接口按工序号排序，历史工单仍使用其发布时绑定的版本。
  for (const step of routing.steps) {
    if (!routes.has(step.bom_id)) routes.set(step.bom_id,[])
    routes.get(step.bom_id)!.push(step)
  }
  const orders = jobs.filter(j => ['PLAN','READY','RUNNING'].includes(j.state))
    .sort((a,b) => a.due.localeCompare(b.due) || a.created_at.localeCompare(b.created_at) || a.id.localeCompare(b.id))
    .map(job => ({
      job, steps:routes.get(job.bom_id)!.filter(s => s.seq >= job.stage),
      index:0, spent:0, start:undefined as number|undefined, finish:undefined as number|undefined
    }))
  const loads:Load[] = []
  for (let day = 0; day < 90; day++) {
    const active = orders.filter(o => o.finish == null)
    if (!active.length) break
    const running = (o:typeof active[number]) => Number(o.job.state === 'RUNNING' && o.index === 0)
    active.sort((a,b) => running(b) - running(a))
    const today = new Map<string,Load>()
    for (const order of active) {
      const {job,steps,index} = order
      const step = steps[index]
      const center = centers.get(step.center_id)!
      if (!today.has(center.id)) {
        const capacity = Math.max(1, Math.floor(center.capacity * percent / 100))
        today.set(center.id,{day,center:center.name,capacity,used:0,entries:[]})
      }
      const load = today.get(center.id)!
      const remaining = step.minutes * job.qty - order.spent
      const minutes = Math.min(remaining,load.capacity - load.used)
      if (!minutes) continue
      load.used += minutes
      load.entries.push({id:job.id,product:job.product_name,title:step.title,seq:step.seq,minutes})
      order.start ??= day
      if (minutes === remaining) {
        // 每张工单每天只进入队列一次，后续工序最早在次日开始。
        order.spent = 0
        if (++order.index === steps.length) order.finish = day
      } else order.spent += minutes
    }
    loads.push(...today.values())
  }
  return {orders,loads}
}
