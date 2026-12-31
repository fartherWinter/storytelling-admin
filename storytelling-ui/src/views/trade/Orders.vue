<script setup lang="ts">
import { computed, onActivated, onDeactivated, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import { can } from '@/utils/permission'
import {validPage} from '@/utils/paging'
import {readError} from '@/utils/feedback'
import { trade, tradeUrl, money, names, time, type Order, type Kind, type PurchaseRequest, type Detail, type History } from '@/api/trade'
import PartnerHistory from './PartnerHistory.vue'
import OrderForm from './OrderForm.vue'
import OrderDetail from './OrderDetail.vue'
import './trade.css'

const props=defineProps<{kind:Kind}>()
const route=useRoute(), router=useRouter()
const purchase=props.kind==='PURCHASE', title=purchase?'采购':'销售', partner=purchase?'供应商':'客户'
const pagePath=purchase?'/trade/purchases':'/trade/sales'
const state=ref(''), keyword=ref(''), current=ref(1), total=ref(0)
const rows=ref<Order[]>([]), requests=ref<PurchaseRequest[]>([])
const loading=ref(false), error=ref(''), detail=ref<Detail>(), form=ref<'request'|'edit'|'create'>()
const history=ref<History>()
const seed=ref<{productId?:number;quantity?:number;warehouseId?:number;reason?:string;requestId?:string;partnerId?:number}>({})
const partnerId=computed(()=>Number(route.query.partnerId)||undefined)
const tabs=computed(()=>[
  {key:'',label:'全部订单'}, ...(purchase?[{key:'REQUEST',label:`采购需求${requests.value.length?` · ${requests.value.length}`:''}`}]:[]),
  ...(can('erp:trade:review')?[{key:'REVIEW',label:'待我审核'}]:[]),
  {key:'PENDING',label:'待审核'},{key:'OPEN',label:purchase?'待收货':'待发货'},{key:'COMPLETED',label:'已履约'}
])
let ticket=0, active=false
async function load(){
  const version=++ticket
  loading.value=true
  error.value=''
  try{
    const [page,required,partnerInfo]=await Promise.all([
      state.value==='REQUEST'?Promise.resolve({records:[],total:0}):
        trade.orders(props.kind,{state:state.value,keyword:keyword.value,current:current.value,partnerId:partnerId.value},true),
      purchase?trade.requests(true):Promise.resolve([]),
      partnerId.value?trade.get<History>(`${tradeUrl}/${props.kind}/partners/${partnerId.value}`,undefined,true):undefined
    ])
    if(version!==ticket)return
    const last=validPage(current.value,page.total,20)
    if(current.value!==last){current.value=last;await load();return}
    rows.value=page.records
    total.value=page.total
    requests.value=route.query.requestId&&state.value==='REQUEST'?required.filter(r=>r.id===route.query.requestId):required
    history.value=partnerInfo
    if(route.query.from==='risk'&&keyword.value===route.query.keyword){
      const exact=rows.value.find(row=>row.orderNo===keyword.value)
      if(exact)await open(exact.id)
    }
  }catch(e){if(version===ticket)error.value=readError(e)}
  finally{if(version===ticket)loading.value=false}
}
function filter(key:string){state.value=key;current.value=1;load()}
function create(request=false,row?:PurchaseRequest){
  seed.value=row?{requestId:row.id,productId:row.productId,quantity:row.quantity,warehouseId:row.warehouseId,reason:row.reason}:
    {partnerId:partnerId.value}
  form.value=request?'request':'create'
}
let openTicket=0
async function open(id:string){
  const version=++openTicket
  try{
    const loaded=await trade.details(props.kind,id)
    if(version===openTicket)detail.value=loaded
  }catch(e){if(version===openTicket)error.value=readError(e)}
}
async function saved(id?:string){
  form.value=undefined
  detail.value=undefined
  keyword.value=''
  filter(id?'':'REQUEST')
  if(id)await open(id)
}
function activate(){
  if(route.path!==pagePath || !active)return
  const q=route.query
  detail.value=undefined
  form.value=undefined
  keyword.value=String(q.keyword||'')
  filter(String(q.state||''))
  if(q.orderId)open(String(q.orderId))
  if(purchase && Number(q.productId) && (can('erp:purchase:request')||can('erp:trade:edit'))){
    seed.value={productId:Number(q.productId),warehouseId:Number(q.warehouseId)||undefined,quantity:Number(q.quantity)||1,
      reason:typeof q.reason==='string'?q.reason:'库存预警补货'}
    form.value=can('erp:purchase:request')?'request':'create'
  }
}
onActivated(()=>{active=true;activate()})
onDeactivated(()=>{active=false;openTicket++;ticket++;detail.value=undefined;form.value=undefined})
watch(()=>route.fullPath,activate)
</script>
<template>
  <section class="page trade" :data-testid="purchase?'purchase-orders':'sales-orders'">
    <header class="page-header">
      <h2>{{title}}管理</h2>
      <div class="trade-actions">
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="purchase&&can('erp:purchase:request')" :type="can('erp:trade:edit')?'default':'primary'" @click="create(true)">发起采购需求</el-button>
        <el-button v-if="can('erp:trade:edit')" type="primary" :icon="Plus" @click="create()">新建{{title}}单</el-button>
      </div>
    </header>
    <section v-if="history" class="trade-history">
      <div class="toolbar"><h3>{{partner}}交易记录</h3>
        <el-button link type="primary" @click="router.replace(pagePath)">清除{{partner}}筛选</el-button>
      </div>
      <PartnerHistory :data="history" :purchase="purchase" @open="open"/>
    </section>
    <nav class="trade-nav" :aria-label="`${title}状态`">
      <button v-for="tab in tabs" :key="tab.key" :aria-pressed="tab.key===state" @click="filter(tab.key)">{{tab.label}}</button>
    </nav>
    <form v-if="state!=='REQUEST'" class="toolbar" @submit.prevent="filter(state)">
      <el-input v-model.trim="keyword" class="trade-search" :prefix-icon="Search" :placeholder="`单号、${partner}、商品或备注`" clearable @clear="filter(state)" />
      <el-select v-model="state" style="width:172px" placeholder="全部状态" @change="filter(state)">
        <el-option label="全部状态" value=""/>
        <el-option v-if="can('erp:trade:review')" label="待我审核" value="REVIEW"/>
        <el-option v-for="key in Object.keys(names).filter(k=>k!=='REQUEST')" :key="key" :label="names[key]" :value="key"/>
      </el-select>
      <el-button native-type="submit">查询</el-button>
      <el-button @click="keyword='';partnerId?router.replace(pagePath):filter('')">清空筛选</el-button>
      <span class="muted">共 {{total}} 单</span>
    </form>
    <div v-if="error" role="alert">{{error}} <el-button link type="primary" @click="load">重试</el-button></div>
    <el-table v-else-if="state==='REQUEST'" v-loading="loading" :data="requests" row-key="id" empty-text="暂无待转单的采购需求">
      <el-table-column prop="productName" label="商品" min-width="154"/>
      <el-table-column prop="warehouseName" label="收货仓" width="108"/>
      <el-table-column prop="quantity" label="需求量" align="right" width="98"/>
      <el-table-column prop="reason" label="申请原因" min-width="180"/>
      <el-table-column prop="owner" label="申请人" width="103"/>
      <el-table-column label="提交时间" min-width="160"><template #default="{row}">{{time(row.createdAt)}}</template></el-table-column>
      <el-table-column v-if="can('erp:trade:edit')" label="操作" width="112" fixed="right">
        <template #default="{row}"><el-button type="primary" link @click="create(false,row)">转采购单</el-button></template>
      </el-table-column>
    </el-table>
    <template v-else>
      <el-table v-loading="loading" :data="rows" row-key="id" :empty-text="keyword||state?'没有符合条件的订单':`暂无${title}订单`">
        <el-table-column :label="`${title}单号`" min-width="198">
          <template #default="{row}">
            <el-button type="primary" link @click="open(row.id)">{{row.orderNo}}</el-button>
            <small class="trade-sub">{{row.owner}} · {{time(row.createdAt)}}</small>
          </template>
        </el-table-column>
        <el-table-column :label="partner" prop="partnerName" min-width="135" show-overflow-tooltip/>
        <el-table-column label="进度" min-width="102">
          <template #default="{row}"><span class="status-chip" :data-state="row.state">{{names[row.state]}}</span></template>
        </el-table-column>
        <el-table-column :label="purchase?'计划到货':'计划发货'" prop="deliveryOn" min-width="117"/>
        <el-table-column :label="purchase?'待收数量':'待发数量'" align="right" width="98">
          <template #default="{row}">{{['APPROVED','PARTIAL','COMPLETED'].includes(row.state)?row.remaining:'—'}}</template>
        </el-table-column>
        <el-table-column label="订单金额" align="right" min-width="130">
          <template #default="{row}"><span class="numeric">{{money(row.total)}}</span></template>
        </el-table-column>
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{row}"><el-button type="primary" link @click="open(row.id)">详情</el-button></template>
        </el-table-column>
      </el-table>
      <el-pagination v-if="total>20" v-model:current-page="current" :total="total" :page-size="20" :pager-count="5"
                     layout="prev,pager,next" @current-change="load"/>
    </template>
    <OrderDetail v-if="detail" :key="`${detail.order.id}-${detail.order.revision}`" :detail="detail"
      @close="detail=undefined;openTicket++" @edit="seed={};form='edit'" @change="open($event);load()" @open="open"/>
    <OrderForm v-if="form" :kind="kind" :request="form==='request'" :seed="seed" :detail="form==='edit'?detail:undefined"
               @cancel="form=undefined" @saved="saved"/>
  </section>
</template>
