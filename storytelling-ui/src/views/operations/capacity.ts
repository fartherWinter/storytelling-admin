export type Job = {
  id:string; bom_id:string; product_name:string; qty:number; state:string; stage:number
  due:string; created_at:string; device_id?:string
}
type Center = {id:string; name:string; capacity:number}
type Step = {bom_id:string; center_id:string; seq:number; title:string; minutes:number}
export type Routing = {centers:Center[]; steps:Step[]}
type Device={id:string;name:string;center_id:string;state:string}
type Readiness={job_id:string;product:string;shortage:number;ready_on:string|null;reason:string}
export type ScheduleData=Routing & {jobs:Job[];devices:Device[];needs:Readiness[];asOf:string}
type Allocation = {id:string; product:string; title:string; seq:number; minutes:number;device?:string;offset:number}
type Load = {day:number; center:string; capacity:number; used:number; entries:Allocation[]}

function resources(data:ScheduleData,start:string,percent:number){
  const ready=new Map<string,{day:number;reason:string}>()
  for(const item of data.needs){
    const day=item.ready_on?Math.max(0,(Date.parse(item.ready_on)-Date.parse(start))/86400000):Infinity
    if(day>(ready.get(item.job_id)?.day??0)){
      ready.set(item.job_id,{day,reason:`${item.product} · ${item.ready_on?`${item.ready_on} 齐套`:item.reason}`})
    }
  }
  const equipment=new Map<string,(Device & {limit:number})[]>()
  for(const center of data.centers){
    const devices=data.devices.filter(d=>d.center_id===center.id).sort((a,b)=>a.id.localeCompare(b.id))
    if(!devices.length)continue
    const cap=Math.max(1,Math.floor(center.capacity*percent/100))
    equipment.set(center.id,devices.map((d,i)=>({...d,limit:Math.floor(cap/devices.length)+Number(i<cap%devices.length)})))
  }
  return {ready,equipment}
}

export function schedule(jobs:Job[], routing:Routing, percent:number, joint?:ReturnType<typeof resources>) {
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
      index:0, spent:0, start:undefined as number|undefined, finish:undefined as number|undefined,
      ready:joint?.ready.get(job.id)?.day??0, reason:joint?.ready.get(job.id)?.reason??'',blocked:''
    }))
  const loads:Load[] = []
  for (let day = 0; day < 90; day++) {
    const active = orders.filter(o => o.finish == null&&!o.blocked)
    if (!active.length) break
    const running = (o:typeof active[number]) => Number(o.job.state === 'RUNNING' && o.index === 0)
    active.sort((a,b) => running(b) - running(a))
    const today = new Map<string,Load>()
    const spent = new Map<string,number>()
    for (const order of active) {
      if(order.ready>day)continue
      const {job,steps,index} = order
      const step = steps[index]
      const center = centers.get(step.center_id)!
      const equipment=joint?.equipment.get(center.id)
      const machines=equipment?.filter(d=>d.state==='READY')
      const bound=index===0?job.device_id:null
      const free=(d:{id:string;limit:number})=>d.limit-(spent.get(d.id)??0)
      const machine=bound?machines?.find(d=>d.id===bound):machines?.sort((a,b)=>free(b)-free(a))[0]
      if(equipment&&!machine){
        order.blocked=bound?'绑定设备停机，复机待确认':`${center.name} 设备停机，复机待确认`
        order.reason ||= order.blocked
        continue
      }
      if (!today.has(center.id)) {
        const capacity = machines?machines.reduce((sum,d)=>sum+d.limit,0):Math.max(1, Math.floor(center.capacity * percent / 100))
        today.set(center.id,{day,center:center.name,capacity,used:0,entries:[]})
      }
      const load = today.get(center.id)!
      const remaining = step.minutes * job.qty - order.spent
      const minutes = Math.min(remaining,machine?free(machine):load.capacity-load.used)
      if (!minutes){
        order.reason ||= `${machine?.name??center.name} 当日产能已满`
        continue
      }
      const offset=machine?spent.get(machine.id)??0:load.used
      if(machine)spent.set(machine.id,offset+minutes)
      load.used += minutes
      load.entries.push({id:job.id,product:job.product_name,title:step.title,seq:step.seq,minutes,device:machine?.name,offset})
      order.start ??= day
      if (minutes === remaining) {
        // 每张工单每天只进入队列一次，后续工序最早在次日开始。
        order.spent = 0
        if (++order.index === steps.length) order.finish = day
      } else {
        order.spent += minutes
        order.reason ||= `${machine?.name??center.name} 当日产能不足`
      }
    }
    loads.push(...[...today.values()].filter(l=>l.used))
  }
  for(const order of orders){
    if(order.finish!=null||order.blocked)continue
    if(!Number.isFinite(order.ready))order.blocked=order.reason
    else{
      order.blocked='超出 90 天试排窗口'
      order.reason=order.reason?`${order.reason}；${order.blocked}`:order.blocked
    }
  }
  return {orders,loads}
}

export function compareSchedules(source:ScheduleData,start:string,percent:number){
  return {
    capacity:schedule(source.jobs,source,percent),
    joint:schedule(source.jobs,source,percent,resources(source,start,percent))
  }
}
