<script setup lang="ts">
import {computed,onActivated,ref} from 'vue'
import {useRoute} from 'vue-router'
import {can} from '@/utils/permission'
import {useOperations,field,pick,short,type Row} from '@/api/operations'
import Desk from './Desk.vue'
import Grid from './Grid.vue'
import CapacityPreview from './CapacityPreview.vue'
import type {Job} from './capacity'
const desk=useOperations('mfg/work-orders'),{rows,items,open}=desk
const route=useRoute(),preview=ref(false)
onActivated(()=>{desk.state.search=String(route.query.keyword||'')})
const edit=can('erp:mfg:release')
const plans=computed(()=>rows.value.map(j=>({...j,gaps:items('needs').filter(n=>n.job_id===j.id&&n.shortage>0).length})))
function supply(n:Row){
  const title=n.source_bom?'转半成品计划':'转采购需求'
  open(title,'mfg/mrp/supply',[],{jobId:n.job_id,productId:n.product_id,quantity:n.shortage},`${n.product_name} · ${n.shortage} 件，来源计划 ${short(n.job_id)}。确认后可在${n.source_bom?'本页下达子计划':'采购管理中转采购单'}。`)
}
</script>
<template>
  <Desk :desk="desk" title="生产计划" subtitle="展开计划核对净需求。用已领数量、可用库存与交期内采购在途抵扣，先满足更早的计划。">
    <template #actions>
      <el-button v-if="can('erp:mfg:view')" :disabled="desk.state.loading||!!desk.state.error" @click="preview=true">产能试排</el-button>
      <el-button v-if="edit" type="primary" @click="open('创建计划','mfg/mrp/runs',[pick('bomId','生产商品与版本',items('boms')),pick('warehouseId','领料与收货仓',items('warehouses')),field('quantity','生产数量','integer'),field('due','计划完工日','date'),pick('projectId','所属项目',items('projects'),true)])">新建生产计划</el-button>
    </template>
    <CapacityPreview v-if="preview" :jobs="items('rows') as Job[]" :needs="items('needs')" :keyword="desk.state.search" @close="preview=false"/>
    <Grid :rows="plans" :cols="{id:'计划号',product_name:'商品',revision:'物料版本',warehouse_name:'仓库',qty:'计划数',gaps:'缺料种类',due:'完工日',project:'项目',parent_id:'上级计划',state:'状态'}" empty="发布物料清单后，即可创建生产计划">
      <template #detail="{row}">
        <h3>物料需求 · {{short(row.id)}}</h3>
        <Grid compact :rows="items('needs').filter(n=>n.job_id===row.id)" :cols="{product_name:'物料',qty:'总需',issued:'已领',available:'可用',inbound:'采购在途',prior_need:'前序待领',shortage:'净缺口',purchase_id:'采购需求',child_id:'子计划'}">
          <template v-if="edit&&row.state==='PLAN'" #actions="{row:n}"><el-button v-if="n.shortage&&!n.purchase_id&&!n.child_id" link type="primary" @click="supply(n)">{{n.source_bom?'转半成品计划':'转采购需求'}}</el-button></template>
        </Grid>
      </template>
      <template v-if="edit" #actions="{row}"><template v-if="row.state==='PLAN'">
        <el-button link type="primary" @click="open('下达工单','mfg/mrp/release',[],{jobId:row.id},`${row.product_name} · ${row.qty} 件。下达后到车间工单领料、派工。`)">下达</el-button>
        <el-button link type="danger" v-if="!row.parent_id" @click="open('作废计划','mfg/mrp/cancel',[],{jobId:row.id},row.product_name+' · '+short(row.id))">作废</el-button>
      </template></template>
    </Grid>
  </Desk>
</template>
