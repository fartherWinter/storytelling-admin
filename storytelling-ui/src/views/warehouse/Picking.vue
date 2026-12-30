<script setup lang="ts">
import {ref,computed,onActivated} from 'vue'
import {useRoute} from 'vue-router'
import {can} from '@/utils/permission'
import {get} from '@/api/chronos'
import {save} from './wms'
type Row={id:string;orderId:string;lineId:number;quantity:number;orderNo:string;product:string;available:number;free:number;code:string;pickId:string;shipmentId:string;signedBy:string;state:string;remaining:number}
const route=useRoute(),shipping=route.path==='/wms/shipments',title=route.meta.title
const data=ref<{orders:Row[];holds:Row[]}>({orders:[],holds:[]}),keyword=ref(''),loading=ref(false),busy=ref(false)
const entries=computed(()=>data.value.holds.filter(h=>shipping?h.state==='CHECKED'||h.shipmentId:!h.shipmentId))
const selected=ref<Row>(),modal=ref(''),value=ref(''),tracking=ref(''),quantity=ref(1),id=ref('')
const edit=can('erp:wms:fulfill')
async function refresh(){loading.value=true;try{data.value=await get('/erp/wms/reservations',{keyword:keyword.value})}finally{loading.value=false}}
function open(row:Row,action:string){selected.value=row;value.value='';tracking.value='';quantity.value=Math.min(row.available,row.free)||1;modal.value=action;id.value=crypto.randomUUID()}
async function submit(){const r=selected.value!;busy.value=true
 try{
  switch(modal.value){
    case '预留库存': await save('reservations',{id:id.value,orderId:r.orderId,lineId:r.lineId,quantity:quantity.value});break
    case '释放预留': await save(`reservations/${r.id}/release`,{});break
    case '创建拣货单': await save('pick-lists',{id:id.value,reservationId:r.id,wave:value.value});break
    case '复核商品': await save(`pick-lists/${r.pickId}/confirm`,{value:value.value});break
    case '发货': await save('shipments',{id:id.value,pickId:r.pickId,carrier:value.value,trackingNo:tracking.value});break
    case '登记签收': await save(`shipments/${r.shipmentId}/sign`,{value:value.value});break
  }
  modal.value='';await refresh()
 }catch{/* request interceptor displays the business error */}finally{busy.value=false}
}
onActivated(refresh)
</script>
<template><section v-loading="loading"><header class="page-header"><h2>{{title}}</h2><el-button @click="$router.push(shipping?'/wms/picking':'/wms/shipments')">{{shipping?'预留与拣货':'发运与签收'}} →</el-button></header>
<div class="toolbar"><el-input v-model.trim="keyword" clearable style="width:300px" placeholder="销售单号、商品编码、波次或运单号" @clear="refresh" @keyup.enter="refresh"/><el-button @click="refresh">查询</el-button></div>
<template v-if="!shipping"><h3>销售待分配</h3><el-table :data="data.orders" empty-text="没有已审核的待发货订单"><el-table-column label="订单" min-width="210"><template #default="{row}"><el-link type="primary" @click="$router.push('/trade/sales?orderId='+row.orderId)">{{row.orderNo}}</el-link><br/><small>{{row.partner}}</small></template></el-table-column><el-table-column prop="product" label="商品" min-width="150"/><el-table-column prop="warehouse" label="仓库"/><el-table-column prop="due" label="待发"/><el-table-column prop="free" label="未分配"/><el-table-column prop="available" label="可用"/><el-table-column v-if="edit" width="112" fixed="right"><template #default="{row}"><el-button type="primary" link :disabled="!row.free||!row.available" @click="open(row,'预留库存')">预留库存</el-button></template></el-table-column></el-table><h3>拣货任务</h3></template>
<el-table :data="entries" empty-text="暂无作业"><el-table-column prop="orderNo" label="销售单号" min-width="190"/><el-table-column prop="product" label="商品" min-width="145"/><el-table-column prop="warehouse" label="仓库"/><el-table-column prop="wave" label="波次"/><el-table-column :prop="shipping?'quantity':'remaining'" label="数量"/><el-table-column v-if="shipping" prop="carrier" label="承运商"/><el-table-column v-if="shipping" prop="trackingNo" label="运单号" min-width="130"/>
<el-table-column label="进度" min-width="110"><template #default="{row}">{{row.signedBy?'已签收 · '+row.signedBy:row.shipmentId?'运输中':row.state==='CHECKED'?'待发货':row.pickId?'待复核':'已预留'}}</template></el-table-column>
<el-table-column v-if="edit" width="170" fixed="right"><template #default="{row}"><template v-if="!shipping"><el-button v-if="!row.pickId" type="primary" link @click="open(row,'创建拣货单')">创建拣货单</el-button><el-button v-if="row.state==='OPEN'" type="primary" link @click="open(row,'复核商品')">复核商品</el-button><el-button link @click="open(row,'释放预留')">释放</el-button></template><el-button v-else-if="!row.signedBy" type="primary" link @click="open(row,row.shipmentId?'登记签收':'发货')">{{row.shipmentId?'登记签收':'发货'}}</el-button></template></el-table-column></el-table>
<el-dialog :model-value="!!modal" @close="modal=''" :title="modal" width="440px"><el-form label-position="top" @submit.prevent="submit"><p>{{selected?.orderNo}} · {{selected?.product}}</p>
<el-form-item v-if="modal==='预留库存'" label="本次预留"><el-input-number v-model="quantity" :precision="0" :min="1" :max="Math.min(selected?.free||1,selected?.available||1)"/></el-form-item>
<p v-else-if="modal==='释放预留'">释放剩余 {{selected?.remaining}} 件，同时取消关联拣货任务。</p>
<el-form-item v-else :label="modal==='发货'?'承运商':modal==='登记签收'?'签收人':modal==='创建拣货单'?'拣货波次（可选）':'扫描或输入商品编码'"><el-input v-model.trim="value" autofocus/></el-form-item>
<el-form-item v-if="modal==='发货'" label="运单号"><el-input v-model.trim="tracking"/></el-form-item><el-button type="primary" native-type="submit" :loading="busy">确认{{modal}}</el-button></el-form></el-dialog>
</section></template>
<style scoped>h3{margin:24px 0 12px}small{color:var(--slate)}</style>
