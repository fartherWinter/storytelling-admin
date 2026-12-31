<script setup lang="ts">
import {ref} from 'vue'
import {can} from '@/utils/permission'
import {useOperations,field,pick,short,type Need} from '@/api/operations'
import {get} from '@/api/chronos'
import {names} from '@/api/trade'
import Desk from './Desk.vue'
import Grid from './Grid.vue'
import CapacityPreview from './CapacityPreview.vue'
import OrderHistory from './OrderHistory.vue'
import {labels} from '@/api/operations'
const desk=useOperations('mfg/work-orders','plan'),{rows,items,open}=desk
const preview=ref(false)
const edit=can('erp:mfg:release')
type Purchase={product_id:number;order_id:string;order_no:string;state:string;delivery_on:string;remaining:number;linked:number}
const related=ref<{need:Need;rows:Purchase[]}>()
async function lookup(n:Need){
  try{
    const rows=await get<Purchase[]>(`/erp/mfg/work-orders/${n.job_id}/purchases`)
    related.value={need:n,rows:rows.filter(row=>row.product_id===n.product_id)}
  }catch{/* 公共提示后可重新查询 */}
}
async function create(){
  if(await desk.options('plan'))open('创建计划','mfg/mrp/runs',[pick('bomId','生产商品与版本',items('boms')),pick('warehouseId','领料与收货仓',items('warehouses')),field('quantity','生产数量','integer'),field('due','计划完工日','date'),pick('projectId','所属项目',items('projects'),true)])
}
function supply(n:Need){
  const title=n.source_bom?'转半成品计划':'转采购需求'
  open(title,'mfg/mrp/supply',[],{jobId:n.job_id,productId:n.product_id,quantity:n.shortage},`${n.product_name} · ${n.shortage} 件，来源计划 ${n.job_id}。确认后可在${n.source_bom?'本页下达子计划':'采购管理中转采购单'}。`)
}
</script>
<template>
  <Desk :desk="desk" title="生产计划" subtitle="展开计划核对净需求。用已领数量、可用库存与交期内采购在途抵扣，先满足更早的计划。">
    <template #actions>
      <el-button v-if="can('erp:mfg:view')" :disabled="desk.state.loading||!!desk.state.error" @click="preview=true">产能试排</el-button>
      <el-button v-if="edit" type="primary" :loading="desk.state.optionsBusy" @click="create">新建生产计划</el-button>
    </template>
    <template #filters><el-select v-model="desk.state.status" aria-label="计划状态" placeholder="全部状态" style="width:150px" @change="desk.search()"><el-option value="" label="全部状态"/><el-option v-for="s in ['PLAN','READY','RUNNING','INSPECT','DONE','CANCELLED']" :key="s" :value="s" :label="labels[s]"/></el-select></template>
    <CapacityPreview v-if="preview" :keyword="desk.state.search" @close="preview=false"/>
    <el-dialog v-if="related" :model-value="true" append-to-body title="在途与关联采购" width="580px" @close="related=undefined">
      <p>{{related.need.product_name}} · 仅已审未收且交期内的余量计入净需求。</p>
      <p v-for="p in related.rows" :key="p.order_id">
        <router-link :to="{path:'/trade/purchases',query:{orderId:p.order_id,from:'plan'}}" @click="related=undefined">{{p.order_no}}</router-link>
        {{p.linked?'本计划关联':'同仓同料'}} · {{names[p.state]}} · {{p.delivery_on.slice(0,10)}} · 余 {{p.remaining}} 件
      </p>
      <p v-if="!related.rows.length">暂无相关采购单</p>
      <router-link v-if="related.need.purchase_id&&!related.rows.some(r=>r.linked)" :to="{path:'/trade/purchases',query:{state:'REQUEST',requestId:related.need.purchase_id,from:'plan'}}" @click="related=undefined">查看待转采购需求</router-link>
    </el-dialog>
    <Grid remote :rows="rows" :cols="{id:'计划号',product_name:'商品',revision:'物料版本',warehouse_name:'仓库',qty:'计划数',gaps:'缺料种类',due:'完工日',project:'项目',parent_id:'上级计划',state:'状态'}" empty="暂无符合条件的生产计划">
      <template #detail="{row}">
        <h3>物料需求 · {{short(row.id)}}</h3>
        <OrderHistory :key="row.id" :id="row.id" v-slot="{needs,job,readAt,reload}">
        <p class="muted">当前原单 · 读取于 {{readAt}} · {{labels[job.state]}} <el-button link type="primary" @click="reload">重新核对</el-button></p>
        <Grid compact :width="172" :rows="needs" :cols="{product_name:'物料',qty:'总需',issued:'已领',available:'可用',inbound:'采购在途',prior_need:'前序待领',shortage:'净缺口',purchase_id:'采购需求',child_id:'子计划'}">
          <template #actions="{row:n}">
            <div v-if="n.child_id"><el-button link type="primary" @click="desk.state.search=n.child_id;desk.state.status='';desk.search()">查看已转子计划</el-button></div>
            <div v-else-if="n.purchase_id">已转采购需求</div>
            <div v-else-if="job.state!=='PLAN'">非计划中，请核对交期</div>
            <div v-else-if="!n.shortage">已补齐，无需转单</div>
            <div v-else-if="!edit">无下达权限，请联系计划员</div>
            <el-button v-else link type="primary" @click="supply(n)">{{n.source_bom?'转半成品计划':'转采购需求'}}</el-button>
            <el-button v-if="can('erp:purchase:list')" link type="primary" @click="lookup(n)">查看在途与关联单</el-button>
          </template>
        </Grid>
        </OrderHistory>
      </template>
      <template v-if="edit" #actions="{row}"><template v-if="row.state==='PLAN'">
        <el-button link type="primary" @click="open('下达工单','mfg/mrp/release',[],{jobId:row.id},`${row.product_name} · ${row.qty} 件。下达后到车间工单领料、派工。`)">下达</el-button>
        <el-button link type="danger" v-if="!row.parent_id" @click="open('作废计划','mfg/mrp/cancel',[],{jobId:row.id},row.product_name+' · '+short(row.id))">作废</el-button>
      </template></template>
    </Grid>
  </Desk>
</template>
