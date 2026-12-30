<script setup lang="ts">
import {computed,ref} from 'vue'
import {can} from '@/utils/permission'
import {useOperations,field,pick,cash,short,type Row} from '@/api/operations'
import Desk from './Desk.vue'
import Grid from './Grid.vue'
const desk=useOperations('mfg/work-orders'),{rows,items,open}=desk
const issue=can('erp:mfg:issue'),work=can('erp:mfg:work')
const state=ref('')
const jobs=computed(()=>rows.value.filter(j=>!['PLAN','CANCELLED'].includes(j.state)&&(!state.value||j.state===state.value)))
function material(n:Row,action:string){
  const job=items('rows').find(r=>r.id===n.job_id)
  const balances=new Map<string,number>()
  if(action==='return'){
    for(const m of items('moves').filter(r=>r.job_id===n.job_id&&r.product_id===n.product_id))
      balances.set(m.lot,(balances.get(m.lot)??0)+(m.action==='I'?m.qty:-m.qty))
  }else for(const l of items('lots').filter(l=>l.product_id===n.product_id&&l.warehouse_id===job?.warehouse_id))balances.set(l.lot,l.qty)
  const lots=[...balances].filter(([,q])=>q>0).map(([id,q])=>({id,name:`${id} / ${q} 件`,q}))
  const qty=action==='issue'?Math.min(lots[0]?.q||1,Math.max(1,n.qty-n.issued)):1
  const fields=[pick('lot','物料批号',lots),field('quantity','数量','integer',false,qty)]
  if(action!=='issue')fields.push(field('note','原因'))
  open(action==='issue'?'领料':action==='extra'?'补料':'退料','mfg/work-orders/'+action,fields,{jobId:n.job_id,productId:n.product_id,lot:lots[0]?.id},`${n.product_name} · 计划 ${n.qty} 件，已领 ${n.issued} 件。按批次分别登记。`)
}
function dispatch(j:Row){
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
    <template #filters><el-select v-model="state" style="width:160px"><el-option value="" label="所有工单"/><el-option value="READY" label="待派工"/><el-option value="RUNNING" label="进行中"/><el-option value="INSPECT" label="待放行"/><el-option value="DONE" label="已完工"/></el-select></template>
    <Grid :rows="jobs" :width="100" :cols="{id:'工单号',product_name:'商品',qty:'投产',stage:'工序号',title:'工序',employee:'操作人',passed:'已放行',scrapped:'报废',state:'状态'}" empty="暂无已下达的工单">
      <template #detail="{row:j}">
        <h3>{{j.warehouse_name}} · 材料 ¥{{cash(j.material)}} / 人工 ¥{{cash(j.labor)}} / 合计 ¥{{cash(Number(j.material)+Number(j.labor))}}</h3>
        <Grid compact :rows="items('needs').filter(n=>n.job_id===j.id)" :cols="{product_name:'物料',qty:'计划用量',issued:'净领用',available:'仓库可用',price:'核算单价'}" :width="158">
          <template v-if="issue&&['READY','RUNNING'].includes(j.state)" #actions="{row:n}">
            <el-button link v-if="n.issued<n.qty" type="primary" @click="material(n,'issue')">领料</el-button>
            <el-button link type="primary" @click="material(n,'extra')">补料</el-button>
            <el-button link v-if="n.issued" type="primary" @click="material(n,'return')">退料</el-button>
          </template>
        </Grid>
        <h3>工序报工</h3><Grid compact :rows="items('reports').filter(x=>x.job_id===j.id)" :cols="{seq:'顺序',title:'工序',name:'操作人',minutes:'实际分钟',reported:'报工时间'}" />
        <h3>收发记录</h3><Grid compact :rows="items('moves').filter(x=>x.job_id===j.id)" :cols="{created_at:'发生时间',action:'业务',product_name:'物料',lot:'批号',qty:'数量',amount:'金额',business_no:'库存单号'}"/>
      </template>
      <template v-if="work" #actions="{row}"><el-button link type="primary" v-if="row.state==='READY'" @click="dispatch(row)">派工</el-button><el-button link type="primary" v-if="row.state==='RUNNING'" @click="report(row)">报工</el-button></template>
    </Grid>
  </Desk>
</template>
