<script setup lang="ts">
import {computed,onActivated,ref} from 'vue'
import {can} from '@/utils/permission'
import {get} from '@/api/chronos'
import {empty,loadPlaces,save} from './wms'
type Lot={id:number;productId:number;code:string;product:string;warehouseId:number;warehouse:string;batchNo:string;serialNo:string;quantity:number;location:string}
const places=ref(empty),keyword=ref(''),kind=ref('lots'),page=ref(1),rows=ref<Lot[]>([]),busy=ref(false)
const actions:Record<string,string>={putaways:'上架入库',issues:'指定出库',relocations:'库内移位',stocktakes:'整仓盘点'}
const fields:Record<string,string>={code:'商品编码',product:'商品',warehouse:'仓库',location:'库位',batchNo:'批号',serialNo:'序列号',expiryDate:'有效期',quantity:'在库数'}
const modal=ref(''),trace=ref<Record<string,unknown>[]>([]),tracing=ref(false),search=ref('')
const products=ref<{productId:number;productName:string;productCode:string}[]>([])
const form=ref(blank()),locations=computed(()=>places.value.locations.filter(i=>i.warehouseId===form.value.warehouseId))
function blank(){return {id:crypto.randomUUID(),quantity:1,productId:undefined as number|undefined,warehouseId:undefined as number|undefined,locationId:0,batchNo:'',expiryDate:'',serialNo:'',strategy:'FEFO',detailId:0}}
let seq=0
async function refresh(){const n=++seq;const list=await get<Lot[]>('/erp/wms/'+kind.value,{keyword:keyword.value,page:page.value});if(seq===n)rows.value=list}
function filter(){page.value=1;refresh()}
async function lookup(k:string){
  const [source,target=source]=places.value.warehouses
  if(!source){products.value=[];return}
  products.value=(await get<{records:typeof products.value}>('/erp/planning/items',{sourceId:source.id,targetId:target.id,keyword:k,size:100})).records
}
async function open(action:string,row?:Lot){
 places.value=await loadPlaces();form.value={...blank(),warehouseId:places.value.warehouses[0]?.id}
 if(row){Object.assign(form.value,{productId:row.productId,warehouseId:row.warehouseId,detailId:row.id,quantity:row.quantity});products.value=[{productId:row.productId,productName:row.product,productCode:row.code}]}
 else await lookup('')
 modal.value=action
}
async function submit(){busy.value=true;try{await save(modal.value,{...form.value,expiryDate:form.value.expiryDate||null});modal.value='';await refresh()}finally{busy.value=false}}
async function history(code:string){search.value=code;tracing.value=true;trace.value=code?await get('/erp/wms/trace/'+encodeURIComponent(code)):[]}
onActivated(refresh)
</script>
<template>
<section><header class="page-header"><h2>批次与追溯</h2><div><el-button @click="history(keyword)">追查流水</el-button><template v-if="can('erp:wms:edit')"><el-button v-if="can('erp:inventory:stocktake')" @click="open('stocktakes')">整仓盘点</el-button><el-button @click="open('issues')">出库</el-button><el-button type="primary" @click="open('putaways')">上架入库</el-button></template></div></header>
<div class="toolbar"><el-radio-group v-model="kind" @change="filter"><el-radio-button value="lots">全部批次</el-radio-button><el-radio-button value="serials">序列号</el-radio-button><el-radio-button value="expiry-alerts">30 天内到期</el-radio-button></el-radio-group><el-input v-model="keyword" clearable style="width:260px" placeholder="商品、批号或序列号" @clear="filter" @keyup.enter="filter"/><el-button @click="filter">查询</el-button></div>
<el-table :data="rows.slice(0,50)" empty-text="没有符合条件的在库记录"><el-table-column v-for="(label,key) in fields" :key="key" :label="label" :prop="String(key)" min-width="110"/><el-table-column label="操作" width="116" fixed="right"><template #default="{row}"><el-button link type="primary" @click="history(row.serialNo||row.code)">追溯</el-button><el-button v-if="can('erp:wms:edit')" link type="primary" @click="open('relocations',row)">移位</el-button></template></el-table-column></el-table>
<div class="pager"><el-button :disabled="page<=1" @click="page--;refresh()">上一页</el-button>{{page}}<el-button :disabled="rows.length<51" @click="page++;refresh()">下一页</el-button></div>
<el-drawer v-model="tracing" title="库存追溯" size="min(840px,100vw)"><div class="toolbar"><el-input v-model.trim="search" style="width:280px" placeholder="订单号、业务号、商品编码、批号或序列号" @keyup.enter="history(search)"/><el-button @click="history(search)">查询</el-button></div><el-table :data="trace"><el-table-column prop="atTime" label="发生时间" width="160"/><el-table-column prop="businessNo" label="库存单号" min-width="180"/><el-table-column prop="orderNo" label="关联订单" min-width="140"/><el-table-column prop="batchNo" label="批号"/><el-table-column prop="serialNo" label="序列号"/><el-table-column prop="warehouse" label="仓库"/><el-table-column prop="location" label="库位"/><el-table-column prop="delta" label="变动"/></el-table></el-drawer>
<el-dialog :model-value="!!modal" @close="modal=''" :title="actions[modal]" width="540px"><el-form label-position="top" @submit.prevent="submit">
<el-form-item label="商品"><el-select filterable remote :remote-method="lookup" :disabled="!!form.detailId" v-model="form.productId" placeholder="按商品名或编码检索"><el-option v-for="p in products" :key="p.productId" :label="p.productName+' · '+p.productCode" :value="p.productId"/></el-select></el-form-item>
<el-form-item label="仓库"><el-select v-model="form.warehouseId" :disabled="!!form.detailId" @change="form.locationId=0"><el-option v-for="w in places.warehouses" :key="w.id" :value="w.id" :label="w.name"/></el-select></el-form-item>
<el-form-item v-if="modal!=='stocktakes'" label="库位"><el-select v-model="form.locationId"><el-option :value="0" :label="modal==='issues'?'所有库位':'默认库位'"/><el-option v-for="l in locations" :key="l.id" :value="l.id" :label="l.zone+' · '+l.code"/></el-select></el-form-item>
<template v-if="modal==='putaways'||modal==='issues'"><el-form-item label="批次"><el-input v-model.trim="form.batchNo" :placeholder="modal==='putaways'?'填写批次号':'留空按出库策略分配'"/></el-form-item>
<el-form-item v-if="modal==='putaways'" label="有效期"><el-date-picker v-model="form.expiryDate" value-format="YYYY-MM-DD" placeholder="可选"/></el-form-item>
<el-form-item v-else label="出库策略"><el-radio-group v-model="form.strategy"><el-radio value="FEFO">临期先出</el-radio><el-radio value="FIFO">先进先出</el-radio></el-radio-group></el-form-item>
<el-form-item label="序列号"><el-input v-model.trim="form.serialNo" placeholder="可选，序列号商品每次一件"/></el-form-item></template>
<el-form-item :label="modal==='stocktakes'?'该商品全仓实盘数':'数量'"><el-input-number v-model="form.quantity" :precision="0" :min="modal==='stocktakes'?0:1"/></el-form-item>
<el-button native-type="submit" type="primary" :loading="busy" :disabled="!form.productId||!form.warehouseId||(!form.batchNo&&modal==='putaways')">确认{{actions[modal]}}</el-button></el-form></el-dialog>
</section></template>
<style scoped>.pager,.page-header>div{display:flex;flex-wrap:wrap;align-items:center;gap:10px}.pager{margin-top:16px;justify-content:flex-end}.page-header .el-button{margin:0}</style>
