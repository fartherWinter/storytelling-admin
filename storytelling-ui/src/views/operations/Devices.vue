<script setup lang="ts">
import {watch} from 'vue'
import {can} from '@/utils/permission'
import {useOperations,field,pick,type Row} from '@/api/operations'
import Desk from './Desk.vue'
import Grid from './Grid.vue'
const desk=useOperations('maintenance/equipment'),{rows,items,open}=desk
const edit=can('erp:maintenance:edit')
function add(){
  open('登记设备','maintenance/equipment',[field('name','设备名称'),pick('centerId','工作中心',items('centers')),pick('assetId','固定资产',items('assets'),true),field('cycle','保养周期（天）','integer',false,30),field('nextDue','下次保养','date')])
}
function part(row:Row){
  open('领用备件','maintenance/tickets/part',[pick('productId','备件',items('products')),pick('warehouseId','出库仓',items('warehouses')),pick('lot','领用批号',[]),field('quantity','件数','integer')],{ticketId:row.ticket},row.name+' · 领用时扣减实际库存。')
}
watch(()=>[desk.state.draft.productId,desk.state.draft.warehouseId],([product,warehouse])=>{
  const lot=desk.state.fields.find(f=>f.key==='lot')
  if(!lot)return
  lot.choices=items('lots').filter(l=>l.product_id===product&&l.warehouse_id===warehouse).map(l=>({id:l.lot,name:`${l.lot} / ${l.qty} 件`}))
  desk.state.draft.lot=lot.choices[0]?.id
})
</script>
<template>
  <Desk :desk="desk" title="设备与维保" subtitle="按下次保养日期排列。停机期间暂停派工与报工，完修后按保养周期更新计划。">
    <template v-if="edit" #actions><el-button type="primary" @click="add">登记设备</el-button></template>
    <Grid :rows="rows" :cols="{name:'设备',center:'工作中心',asset_code:'资产编号',cycle_days:'保养周期（天）',next_due:'下次保养',days_left:'剩余天数',state:'状态'}" empty="暂无设备，请先维护工作中心">
      <template v-if="edit" #actions="{row}">
        <el-button v-if="!row.ticket" link type="primary" @click="open('停机维保','maintenance/tickets/start',[field('started','停机时间','time'),field('reason','故障或保养事项')],{deviceId:row.id},row.name)">停机维保</el-button>
        <template v-else><el-button link type="primary" @click="part(row)">领备件</el-button><el-button link type="primary" @click="open('完修复机','maintenance/tickets/complete',[field('ended','复机时间','time'),field('resolution','维修结果')],{ticketId:row.ticket},row.name+' · '+row.reason)">复机</el-button></template>
      </template>
    </Grid>
    <section class="panel"><el-tabs><el-tab-pane label="停机记录"><Grid :rows="items('repairs')" :cols="{name:'设备',reason:'停机原因',started:'开始',ended:'结束',minutes:'停机分钟',resolution:'处理结果',parts_cost:'备件成本'}"/></el-tab-pane>
    <el-tab-pane label="备件明细"><Grid :rows="items('parts')" :cols="{name:'设备',product_name:'备件',lot:'批号',qty:'件数',amount:'金额',business_no:'库存单据'}"/></el-tab-pane></el-tabs></section>
  </Desk>
</template>
