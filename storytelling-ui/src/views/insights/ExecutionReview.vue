<script setup lang="ts">
import {computed, ref, watch} from 'vue'
import {get} from '@/api/chronos'
import {labels} from '@/api/operations'
import {money,names,time} from '@/api/trade'
import {can} from '@/utils/permission'
import {readError} from '@/utils/feedback'
import {dateAt} from '../chronos/demand'
import {compareSchedules,type ScheduleData} from '../operations/capacity'
import {reviewCsv,type Review,type Reviewed} from './projection'

const props=defineProps<{review:Review;id:string;filter?:{document:string};active:boolean}>()
const keyword=ref(''),page=ref(1),percent=ref(100)
const source=ref<ScheduleData>(),error=ref(''),loading=ref(false)
const allowed=can('erp:mfg:plan')&&can('erp:mfg:view')
const plans=computed(()=>props.review.execution.some(r=>r.kind==='MAKE'&&r.currentState&&['PLAN','READY','RUNNING'].includes(r.currentState)))
async function load(){
  if(!allowed||!plans.value||loading.value)return
  loading.value=true;error.value=''
  try{source.value=await get<ScheduleData>('/erp/mfg/work-orders/schedule',undefined,true)}
  catch(e){source.value=undefined;error.value=readError(e)}
  finally{loading.value=false}
}
watch(()=>props.filter,v=>{if(v)keyword.value=v.document},{immediate:true})
watch(()=>props.review,()=>{source.value=undefined;if(props.active)load()})
watch(()=>props.active,on=>{if(on&&!source.value)load()},{immediate:true})
watch(keyword,()=>page.value=1)
const rows=computed<Reviewed[]>(()=>{
  const data=source.value,start=data?.asOf.slice(0,10)
  const pair=data&&start?compareSchedules(data,start,percent.value):undefined
  const capacity=new Map(pair?.capacity.orders.map(o=>[o.job.id,o]))
  const joint=new Map(pair?.joint.orders.map(o=>[o.job.id,o]))
  return props.review.execution.map(row=>{
    if(row.kind!=='MAKE'||!start||!row.currentState)return row
    const c=capacity.get(row.document),j=joint.get(row.document)
    const capacityEnd=c?.finish==null?undefined:dateAt(start,c.finish)
    const jointEnd=j?.finish==null?undefined:dateAt(start,j.finish)
    const daysLate=jointEnd?(Date.parse(jointEnd)-Date.parse(row.due))/86400000:undefined
    const reason=j?.reason||j?.blocked||(!j&&['PLAN','READY','RUNNING'].includes(row.currentState)?'无法匹配当前排程':'')
    return {...row,capacityEnd,jointEnd,daysLate,reason}
  })
})
const visible=computed(()=>rows.value.filter(row=>row.document.toLowerCase().includes(keyword.value.toLowerCase())))
function original(row:Reviewed){
  const path=row.kind==='MAKE'?'/mfg/plans':row.kind==='SALE'?'/trade/sales':'/trade/purchases'
  return {path,query:{keyword:row.document,from:'risk'}}
}
function download(){
  const link=document.createElement('a')
  const csv=reviewCsv(props.review,visible.value,source.value?.asOf)
  link.href=URL.createObjectURL(new Blob([csv],{type:'text/csv;charset=utf-8'}))
  link.download=`履约复盘-${props.id}-${percent.value}.csv`
  link.click()
  setTimeout(()=>URL.revokeObjectURL(link.href),1000)
}
</script>
<template>
  <section class="execution">
    <p>快照 {{time(review.from)}} 至 {{time(review.until)}}{{review.partial?'（当日进行中，基线为当日日末）':'（期末不含）'}}。净收发扣退货，生产只计放行入库。当前状态取自 {{time(review.asOf)}}。</p>
    <div class="toolbar">
      <el-input v-model.trim="keyword" clearable aria-label="复盘单号" placeholder="按完整单号或关键字检索" style="width:min(300px,100%)"/>
      <el-button :disabled="loading" @click="download">导出复盘明细</el-button>
      <span>共 {{visible.length}} 行</span>
    </div>
    <div v-if="allowed&&plans" class="toolbar">
      <el-radio-group v-model="percent" aria-label="复盘日产能比例">
        <el-radio-button v-for="n in [80,100,120]" :key="n" :value="n">{{n}}%</el-radio-button>
      </el-radio-group>
      <span v-if="source">试排 {{time(source.asOf)}} · 当日起 90 天，全部有效工单参与。预计完工不代表实际放行或交付。</span>
      <span v-if="error" role="alert">{{error}} <el-button @click="load">重试</el-button></span>
    </div>
    <p v-if="!visible.length">没有匹配且有权查看的业务明细。</p>
    <article v-for="r in visible.slice((page-1)*10,page*10)" :key="r.document+r.key" v-loading="loading">
      <div class="subject">
        <b>{{r.kind==='MAKE'?'工单放行':r.kind==='SALE'?'销售净发货':'采购净入库'}} · {{r.status}}</b>
        <router-link v-if="r.currentState" :to="original(r)">{{r.document}}</router-link>
        <span v-else>{{r.document}}</span>
      </div>
      <div>{{r.product?`${r.product} · ${r.warehouse}`:`${r.key} · 历史快照未记录`}} · 原交期 {{r.due}} · 原待履约 {{r.required}} 件</div>
      <div>同期基线 {{r.expected}} · 压力 {{r.stress}} · 实际 {{r.actual??'—'}} · 偏差 {{r.difference??'—'}} 件
        <span v-if="r.amount!=null"> · 实际净额 {{money(r.amount)}}</span>
        <span v-if="r.last"> · 末次事件 {{time(r.last)}}</span>
      </div>
      <div v-if="r.currentState">当前 {{labels[r.currentState]||names[r.currentState]||r.currentState}}<span v-if="r.stage"> · 第 {{r.stage}} 道工序</span></div>
      <div v-for="link in r.links" :key="link.request||link.child">
        {{link.product}} · {{link.request?'采购需求':'子计划'}}
        <router-link v-if="link.child" :to="{path:'/mfg/plans',query:{keyword:link.child,from:'risk'}}">{{link.child}}</router-link>
        <span v-else>{{link.request}}</span>
        <template v-if="link.number"> →
          <router-link :to="{path:'/trade/purchases',query:{orderId:link.orderId,from:'risk'}}">{{link.number}}</router-link>
          · {{names[link.state!]}} · 当前净收 {{link.received??'—'}} 件
        </template>
      </div>
      <div v-if="r.kind==='MAKE'&&r.currentState&&['PLAN','READY','RUNNING'].includes(r.currentState)" class="estimate">
        <template v-if="allowed">
          仅产能预计完工 {{r.capacityEnd||'待确认'}} · 联合预计完工 {{r.jointEnd||'待确认'}}
          <b v-if="r.daysLate!=null"> · {{r.daysLate>0?`预计延期 ${r.daysLate} 天`:r.daysLate<0?`预计提前 ${-r.daysLate} 天`:'预计按期'}}</b>
          <span v-if="r.reason"> · {{r.reason}}</span> · 尚未实际完成
        </template>
        <span v-else>无工艺试排权限</span>
      </div>
    </article>
    <el-pagination v-if="visible.length>10" v-model:current-page="page" :page-size="10" :total="visible.length" layout="prev,pager,next" :pager-count="5"/>
  </section>
</template>
<style scoped>
.execution{line-height:1.75;overflow-wrap:anywhere}.execution p{color:var(--slate)}
article{border-top:1px solid var(--line);padding:15px 0}.subject{display:flex;flex-wrap:wrap;gap:4px 20px}
.estimate{margin-top:8px;padding:8px 12px;background:var(--tint);border-radius:6px}a{color:var(--brand)}
</style>
