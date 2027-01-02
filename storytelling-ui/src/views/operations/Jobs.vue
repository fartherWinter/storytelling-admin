<script setup lang="ts">
import {can} from '@/utils/permission'
import {ref} from 'vue'
import {get} from '@/api/chronos'
import {readError} from '@/utils/feedback'
import {useOperations,field,pick,cash,short,type Row} from '@/api/operations'
import Desk from './Desk.vue'
import Grid from './Grid.vue'
import OrderHistory from './OrderHistory.vue'
const desk=useOperations('mfg/work-orders','shop'),{rows,items,open}=desk
const issue=can('erp:mfg:issue'),work=can('erp:mfg:work')
const trace=ref<any>(),traceError=ref(''),traceLoading=ref(false)
async function showTrace(job:Row){
  traceLoading.value=true;traceError.value='';trace.value=undefined
  try{trace.value=await get<any>('/erp/mfg/trace/'+encodeURIComponent(job.id),undefined,true)}
  catch(e){traceError.value=readError(e)}
  finally{traceLoading.value=false}
}
async function material(n:Row,action:string,moves:Row[]){
  if(action!=='return'&&!await desk.options('issue'))return
  const job=items('rows').find(r=>r.id===n.job_id)
  const balances=new Map<string,number>()
  if(action==='return'){
    for(const m of moves.filter(r=>r.product_id===n.product_id))
      balances.set(m.lot,(balances.get(m.lot)??0)+(m.action==='I'?m.qty:-m.qty))
  }else for(const l of items('lots').filter(l=>l.product_id===n.product_id&&l.warehouse_id===job?.warehouse_id))balances.set(l.lot,l.qty)
  const lots=[...balances].filter(([,q])=>q>0).map(([id,q])=>({id,name:`${id} / ${q} 件`,q}))
  const qty=action==='issue'?Math.min(lots[0]?.q||1,Math.max(1,n.qty-n.issued)):1
  const fields=[pick('lot','物料批号',lots),field('quantity','数量','integer',false,qty)]
  if(action!=='issue')fields.push(field('note','原因'))
  open(action==='issue'?'领料':action==='extra'?'补料':'退料','mfg/work-orders/'+action,fields,{jobId:n.job_id,productId:n.product_id,lot:lots[0]?.id},`${n.product_name} · 计划 ${n.qty} 件，已领 ${n.issued} 件。按批次分别登记。`)
}
async function dispatch(j:Row){
  if(!await desk.options('dispatch'))return
  const devices=items('devices').filter(d=>d.center_id===j.center_id)
  const fields=[pick('employeeId','操作人',items('employees').map(e=>({...e,name:e.name+(e.skills?' / '+e.skills:'')})))]
  if(devices.length)fields.push(pick('deviceId','可用设备',devices.filter(d=>d.state==='READY')))
  open('派工','mfg/work-orders/dispatch',fields,{jobId:j.id,stage:j.stage},`${j.center} · ${j.title} · 计划 ${j.planned_minutes} 分钟，每日产能 ${j.capacity} 分钟。`)
}
function report(j:Row){
  open('确认报工','mfg/work-orders/report',[field('minutes','实际用时（分钟）','integer',false,j.planned_minutes),field('lot','完工批号','text',false,short(j.id)),field('standard','完工检验标准')],{jobId:j.id,stage:j.stage},`${j.title} · 全批 ${j.qty} 件。最后一道工序将转待检，工时费用请提前提交审批。`)
}
</script>
<template>
  <Desk :desk="desk" title="车间工单" subtitle="展开工单办理领料、补料与退料，核对报工和入库记录。合格放行后才计入可用库存。">
    <template #filters><el-select v-model="desk.state.status" @change="desk.search()" style="width:160px"><el-option value="" label="所有工单"/><el-option value="READY" label="待派工"/><el-option value="RUNNING" label="进行中"/><el-option value="INSPECT" label="待放行"/><el-option value="DONE" label="已完工"/></el-select></template>
    <Grid remote :rows="rows" :width="100" :cols="{id:'工单号',product_name:'商品',qty:'投产',stage:'工序号',title:'工序',employee:'操作人',passed:'已放行',scrapped:'报废',state:'状态'}" empty="暂无已下达的工单">
      <template #detail="{row:j}">
        <h3>{{j.warehouse_name}} · 材料 ¥{{cash(j.material)}} / 人工 ¥{{cash(j.labor)}} / 合计 ¥{{cash(Number(j.material)+Number(j.labor))}}</h3>
        <OrderHistory :key="j.id" :id="j.id" v-slot="{needs,moves,reports}">
        <Grid compact :rows="needs" :cols="{product_name:'物料',qty:'计划用量',issued:'净领用',available:'仓库可用',price:'核算单价'}" :width="158">
          <template v-if="issue&&['READY','RUNNING'].includes(j.state)" #actions="{row:n}">
            <el-button link v-if="n.issued<n.qty" type="primary" @click="material(n,'issue',moves)">领料</el-button>
            <el-button link type="primary" @click="material(n,'extra',moves)">补料</el-button>
            <el-button link v-if="n.issued" type="primary" @click="material(n,'return',moves)">退料</el-button>
          </template>
        </Grid>
        <h3>工序报工</h3><Grid compact :rows="reports" :cols="{seq:'顺序',title:'工序',name:'操作人',minutes:'实际分钟',reported:'报工时间'}" />
        <h3>收发记录</h3><Grid compact :rows="moves" :cols="{created_at:'发生时间',action:'业务',product_name:'物料',lot:'批号',qty:'数量',amount:'金额',business_no:'库存单号'}"/>
        </OrderHistory>
      </template>
      <template #actions="{row}"><el-button link type="primary" @click="showTrace(row)">全链路</el-button><el-button link type="primary" v-if="work&&row.state==='READY'" @click="dispatch(row)">派工</el-button><el-button link type="primary" v-if="work&&row.state==='RUNNING'" @click="report(row)">报工</el-button></template>
    </Grid>
    <el-dialog :model-value="!!trace" title="工单全链路" width="min(1000px,94vw)" @close="trace=undefined">
      <el-alert v-if="traceError" type="error" :title="traceError" :closable="false"/>
      <section v-if="trace" v-loading="traceLoading" class="trace-panel">
        <h3>{{trace.job?.id}} · {{trace.job?.product_name}} · {{trace.state}}</h3>
        <p>待同步财务来源 {{trace.pendingSources??0}} 条</p>
        <el-collapse>
          <el-collapse-item title="质量检验" name="quality"><Grid compact :rows="trace.inspections||[]" :cols="{id:'检验号',kind:'来源',lot:'批号',qty:'送检',passed:'通过',scrapped:'报废',state:'状态'}"/></el-collapse-item>
          <el-collapse-item title="报工、领料与成本" name="production"><Grid compact :rows="trace.reports||[]" :cols="{seq:'工序',title:'工序',employee:'操作人',qty:'数量',minutes:'分钟'}"/><Grid compact :rows="trace.movements||[]" :cols="{created_at:'时间',business_no:'库存单',action:'业务',product_name:'商品',lot:'批号',qty:'数量',amount:'金额'}"/><Grid compact :rows="trace.costs||[]" :cols="{business_no:'库存单',quantity:'数量',cost:'成本',source_state:'来源',voucher:'凭证',voucher_status:'凭证状态'}"/></el-collapse-item>
          <el-collapse-item title="财务凭证与单据关系" name="finance"><Grid compact :rows="trace.vouchers||[]" :cols="{id:'凭证',source:'来源',period:'期间',status:'状态',memo:'摘要'}"/><Grid compact :rows="trace.links||[]" :cols="{source_no:'来源',target_no:'目标',relation:'关系',created_at:'时间'}"/></el-collapse-item>
        </el-collapse>
      </section>
    </el-dialog>
  </Desk>
</template>
<style scoped>
.trace-panel{overflow-wrap:anywhere}.trace-panel p{line-height:1.7}
</style>
