<script setup lang="ts">
import {computed,ref} from 'vue'
import {can} from '@/utils/permission'
import {useOperations,field,pick,type Row} from '@/api/operations'
import Desk from './Desk.vue'
import Grid from './Grid.vue'
const desk=useOperations('qms/inspections'),{rows,items,open}=desk
const edit=can('erp:qms:decide'),state=ref('')
const queue=computed(()=>rows.value.filter(r=>!state.value||r.state===state.value))
function create(incoming:boolean){
  const source=incoming?pick('lineId','采购行与可检数量',items('purchases').map(l=>({...l,name:`${l.name} / ${l.remaining} 件`}))):pick('jobId','在制工单',items('jobs'))
  open(incoming?'登记来料检验':'登记过程检验','qms/inspections',[source,field('quantity','检验数量','integer'),field('lot','批号'),field('standard','验收标准')],{kind:incoming?'INCOMING':'PROCESS'},incoming?'登记后这部分数量暂停普通收货，检验放行时自动收货、确认应付。':'过程检验未处置前不能提交本工序报工。')
}
function dispose(row:Row,action:string){
  const fields=[field('note','检验结果或处置说明')]
  if(action==='decide')fields.unshift({...field('passed','本次合格数量','integer',false,row.remaining),min:0})
  const title=action==='decide'?'登记结果':action==='rework'?'返工复检':row.kind==='INCOMING'?'拒收余量':'报废余量'
  open(title,'qms/inspections/'+action,fields,{inspectionId:row.id},`${row.product_name} · ${row.lot} · ${row.remaining} 件。${action==='decide'?'未合格部分将进入隔离。':row.standard}`)
}
</script>
<template>
  <Desk :desk="desk" title="检验与追溯" subtitle="按批号追查来料、在制品和完工检验。展开记录核对放行、隔离与返工历史。" search="批号、采购单号、商品或工单号">
    <template v-if="edit" #actions><el-button @click="create(false)">过程检验</el-button><el-button type="primary" @click="create(true)">来料检验</el-button></template>
    <template #filters><el-select v-model="state" style="width:150px"><el-option label="全部检验" value=""/><el-option label="待检" value="PENDING"/><el-option label="隔离中" value="QUARANTINE"/><el-option label="已处置" value="CLOSED"/></el-select></template>
    <Grid :rows="queue" :cols="{lot:'批号',kind:'来源',product_name:'商品',qty:'送检',passed:'通过',remaining:'待处理',scrapped:'报废或拒收',state:'状态'}" :width="175" empty="暂无匹配的检验批次">
      <template #detail="{row}"><p>{{row.order_no||row.job_id}} · {{row.standard}}</p>
        <Grid compact :rows="items('history').filter(a=>a.inspection_id===row.id)" :cols="{recorded:'时间',inspector:'检验人',action:'动作',qty:'处置数',note:'说明',business_no:'采购入库单'}"/>
        <template v-if="row.job_id"><h3>工单用料与成品追溯</h3><Grid compact :rows="items('trace').filter(a=>a.job_id===row.job_id)" :cols="{action:'业务',product_name:'商品',lot:'关联批号',qty:'数量',business_no:'库存单号'}"/></template>
      </template>
      <template v-if="edit" #actions="{row}">
        <el-button link type="primary" v-if="row.state==='PENDING'" @click="dispose(row,'decide')">登记结果</el-button>
        <template v-if="row.state==='QUARANTINE'"><el-button link type="primary" @click="dispose(row,'rework')">返工复检</el-button><el-button v-if="row.kind!=='PROCESS'" link type="danger" @click="dispose(row,'scrap')">{{row.kind==='INCOMING'?'拒收':'报废'}}</el-button></template>
      </template>
    </Grid>
  </Desk>
</template>
