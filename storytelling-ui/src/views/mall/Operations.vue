<script setup lang="ts">
import { computed, onActivated, onDeactivated, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { can } from '@/utils/permission'
import {
  areas, kindLabels, orderLabels, read, reviewLabels, stateLabels, stamp, yuan,
  type Aftercare, type Area, type Detail, type Difference, type Order, type Page, type Review, type Summary
} from '@/api/mall'
import Analysis from './Analysis.vue'
import Catalog from './Catalog.vue'
import OperateDialog from './OperateDialog.vue'
import OrderTimeline from './OrderTimeline.vue'
import './mall.css'

const route=useRoute()
const router=useRouter()
const area=ref<Area>('orders')
const catalog=ref<InstanceType<typeof Catalog>>()
const analysis=ref<InstanceType<typeof Analysis>>()
const dialog=ref<InstanceType<typeof OperateDialog>>()
const summary=ref<Summary>()
const summaryError=ref(false)
const filters=ref({status:'',keyword:'',negative:false,current:1})
const records=ref<(Aftercare|Order|Review|Difference)[]>([])
const orders=computed(()=>records.value as Order[])
const returns=computed(()=>records.value as Aftercare[])
const reviews=computed(()=>records.value as Review[])
const differences=computed(()=>records.value as Difference[])
const total=ref(0)
const busy=ref(false)
const error=ref(false)
const detail=ref<Detail>()
const detailId=ref(0)
const detailOpen=ref(false)
const detailError=ref(false)
const openReview=computed(()=>can('mall:review:manage'))
const aftercare=computed(()=>can('mall:aftercare:manage'))
const options=computed<Record<string,string>>(()=>{
  if (area.value==='returns') return {OPEN:'待处理',...stateLabels}
  if (area.value==='reviews') return Object.fromEntries(reviewLabels.map((label,i)=>[i,label]))
  if (area.value==='reconcile') return {'1':'有差异','0':'一致'}
  return Object.fromEntries(orderLabels.map((label,i)=>[i,label]))
})
const shortcuts=computed(()=>[
  {area:'orders' as const,status:'1',label:'待发货',count:summary.value?.pendingShipment},
  {area:'returns' as const,status:'OPEN',label:'待处理售后',count:summary.value?.pendingReturn},
  {area:'reviews' as const,status:'0',label:'评价待审',count:summary.value?.pendingReview}
])
let active=false
let revision=0
let detailVersion=0
async function counts() {
  summaryError.value=false
  try {summary.value=await read('summary')}
  catch {summaryError.value=true;summary.value=undefined}
}
async function load() {
  const version=++revision
  if(area.value==='analytics'||area.value==='products') return
  busy.value=true
  error.value=false
  try {
    const response=await read<Page<Order|Aftercare|Review|Difference>>(area.value,{...filters.value,size:12})
    if(version!==revision) return
    records.value=response.records
    total.value=response.total
    if(!response.records.length && filters.value.current>1) {
      filters.value.current=Math.max(1,Math.ceil(response.total/12))
      await load()
    }
  } catch { if(version===revision) error.value=true }
  finally {if(version===revision) busy.value=false}
}
function refresh() {
  counts()
  if(area.value==='products') catalog.value?.load()
  else if(area.value==='analytics') analysis.value?.load()
  else load()
}
function sync() {
  if(!active||route.path!=='/mall/operations') return
  const tab=String(route.query.tab??'')
  area.value=Object.hasOwn(areas,tab) ? tab as Area:'orders'
  const status=String(route.query.status??'')
  filters.value={status:Object.hasOwn(options.value,status)?status:'',keyword:String(route.query.keyword??''),
    negative:area.value==='reviews'&&route.query.negative==='1',current:Math.max(1,Math.trunc(Number(route.query.page)||1))}
  records.value=[]
  total.value=0
  detailOpen.value=false
  load()
}
function change(tab:Area,status='',keyword='',negative=false,page=1) {
  const query={tab,status:status||undefined,keyword:keyword||undefined,negative:negative?'1':undefined,
    page:page>1?String(page):undefined}
  if(router.resolve({path:'/mall/operations',query}).fullPath===route.fullPath) sync()
  else router.push({path:'/mall/operations',query})
}
function submit(page=1) {
  const f=filters.value
  change(area.value,f.status,f.keyword,f.negative,page)
}
async function inspect(id:number) {
  const version=++detailVersion
  detail.value=undefined
  detailId.value=id
  detailOpen.value=true
  detailError.value=false
  try {
    const result=await read<Detail>(`orders/${id}`)
    if(version===detailVersion) detail.value=result
  } catch { if(version===detailVersion) detailError.value=true }
}
function enter() {
  if(active)return
  active=true
  sync()
  counts()
}
onMounted(enter)
onActivated(enter)
onDeactivated(()=>{active=false;revision++;detailVersion++})
watch(()=>route.fullPath,sync)
</script>
<template>
  <section class="page mall" data-testid="mall-operations">
    <header class="page-header">
      <h2>商城运营</h2>
      <div class="queue">
        <button v-for="item in shortcuts" :key="item.area" @click="change(item.area,item.status)">
          {{ item.label }} <b>{{ item.count ?? '—' }}</b>
        </button>
        <el-button :loading="busy && !['products','analytics'].includes(area)" @click="refresh">刷新</el-button>
      </div>
    </header>
    <p v-if="summaryError" class="muted">待办数量暂不可用，请刷新重试。</p>
    <nav class="mall-nav" aria-label="商城运营模块">
      <button v-for="(label,key) in areas" :key="key" :aria-pressed="area===key" @click="change(key)">{{ label }}</button>
    </nav>
    <div class="panel mall-panel">
      <Catalog v-if="area==='products'" ref="catalog" @changed="counts"/>
      <Analysis v-else-if="area==='analytics'" ref="analysis"/>
      <template v-else>
        <form class="toolbar" @submit.prevent="submit()">
          <el-input v-model.trim="filters.keyword" :placeholder="area==='reconcile'?'商品、SKU 或仓库':area==='reviews'?'订单号、商品或评价内容':'订单号、商品或 SKU'"
            maxlength="200" clearable style="max-width:300px"/>
          <el-select v-model="filters.status" style="max-width:165px" clearable placeholder="全部状态" aria-label="状态筛选">
            <el-option v-for="(label,key) in options" :key="key" :label="label" :value="String(key)"/>
          </el-select>
          <el-checkbox v-if="area==='reviews'" v-model="filters.negative">只看差评（≤ 2 分）</el-checkbox>
          <el-button type="primary" native-type="submit">查询</el-button><el-button text @click="change(area)">重置</el-button>
          <span v-if="!error && !busy" class="muted result-total">共 {{ total }} 条</span>
        </form>
        <p v-if="area==='reconcile'" class="muted">仅比较当前生效的映射。差异 = 商城 SKU 库存 − 对应 ERP 仓可用量。两套库存分别记账。</p>
        <el-result v-if="error" title="暂时无法获取数据"><template #extra><el-button @click="load">重试</el-button></template></el-result>
        <el-skeleton v-else-if="busy" :rows="6" animated/>
        <el-empty v-else-if="!records.length" :description="area==='reconcile'?'没有符合条件的生效映射':`没有符合条件的${areas[area]}记录`" :image-size="86"/>
        <template v-else>
          <table v-if="area==='orders'" class="mall-list" data-testid="mall-orders">
            <thead><tr><th>订单 / 下单时间</th><th>商品与规格</th><th>数量</th><th>实付</th><th>状态</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-for="o in orders" :key="o.id">
                <td><button class="order-link" @click="inspect(o.id)">{{ o.orderNo }}</button><small>{{ stamp(o.createdAt) }}</small></td>
                <td data-label="商品"><b>{{ o.productName }}</b><small>{{ o.skuName }} · {{ o.skuCode }}</small></td>
                <td data-label="数量">{{ o.quantity }}</td><td data-label="实付">{{ yuan(o.paid) }}</td>
                <td data-label="状态"><span class="status-chip" :class="{attention:o.status===1 && !o.caseState}">{{ o.status===1&&o.caseState?'已付款':orderLabels[o.status] }}</span>
                  <small v-if="o.caseState">{{ stateLabels[o.caseState] }}</small></td>
                <td>
                  <el-button link @click="inspect(o.id)">详情</el-button>
                  <el-button v-if="o.status===1 && !o.caseId && can('mall:order:ship')" link type="primary" @click="dialog?.open('SHIP',o)">发货</el-button>
                  <el-button v-if="aftercare && [1,2,3].includes(o.status) && !o.caseId" link type="primary" @click="dialog?.open('OPEN',o)">登记售后</el-button>
                  <el-button v-if="o.caseId" link type="primary" @click="change('returns','',o.orderNo)">查售后</el-button>
                </td>
              </tr>
            </tbody>
          </table>
          <table v-else-if="area==='returns'" class="mall-list" data-testid="mall-returns">
            <thead><tr><th>售后 / 订单</th><th>商品与原因</th><th>退款金额</th><th>进度</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-for="r in returns" :key="r.id">
                <td><b>{{ kindLabels[r.kind] }} #{{ r.id }}</b><small>{{ r.orderNo }}</small><small>{{ stamp(r.createdAt) }}</small></td>
                <td data-label="商品"><b>{{ r.productName }} · {{ r.skuName }} × {{ r.quantity }}</b><small>{{ r.reason }}</small></td>
                <td data-label="退款">{{ r.kind==='EXCHANGE'?'—':yuan(r.amount) }}</td>
                <td data-label="进度"><span class="status-chip">{{ stateLabels[r.state] }}</span></td>
                <td><el-button link @click="inspect(r.orderId)">详情</el-button>
                  <template v-if="aftercare">
                    <template v-if="r.state==='PENDING'"><el-button link type="primary" @click="dialog?.open('APPROVE',r)">通过</el-button><el-button link type="danger" @click="dialog?.open('REJECT',r)">驳回</el-button></template>
                    <el-button v-if="r.state==='RECEIVING'" link type="primary" @click="dialog?.open('RECEIVE',r)">验收入库</el-button>
                    <el-button v-if="r.state==='REPLACING'" link type="primary" @click="dialog?.open('REPLACE',r)">补发</el-button>
                    <el-button v-if="r.state==='REFUNDING'" link type="primary" @click="dialog?.open('REFUND',r)">登记退款</el-button>
                  </template>
                </td>
              </tr>
            </tbody>
          </table>
          <table v-else-if="area==='reviews'" class="mall-list" data-testid="mall-reviews">
            <thead><tr><th>商品 / 订单</th><th>评价内容</th><th>评分</th><th>审核状态</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-for="r in reviews" :key="r.id">
                <td><b>{{ r.productName }}</b><small>{{ r.orderNo }}</small><small>{{ stamp(r.createdAt) }}</small></td>
                <td data-label="评价">{{ r.content }}<small v-if="r.reply">商家回复：{{ r.reply }}</small></td>
                <td data-label="评分"><b :class="{attention:r.rating<=2}">{{ r.rating }} 分</b><small>{{ r.likes }} 赞</small></td>
                <td data-label="审核">{{ reviewLabels[r.status] }}<small v-if="r.remark">{{ r.remark }}</small></td>
                <td><el-button link @click="inspect(r.orderId)">订单</el-button>
                  <template v-if="openReview && !r.status"><el-button link type="primary" @click="dialog?.open('PASS',r)">通过</el-button>
                    <el-button link type="danger" @click="dialog?.open('DECLINE',r)">驳回</el-button></template>
                  <el-button v-if="openReview && r.status===1 && !r.reply" link type="primary" @click="dialog?.open('REPLY',r)">回复</el-button>
                </td>
              </tr>
            </tbody>
          </table>
          <table v-else class="mall-list" data-testid="mall-reconcile">
            <thead><tr><th>商城规格</th><th>ERP 商品 / 仓库</th><th>商城库存</th><th>ERP 可用</th><th>差异</th><th v-if="can('erp:inventory:list')">操作</th></tr></thead>
            <tbody>
              <tr v-for="r in differences" :key="r.id">
                <td><b>{{ r.skuName }}</b><small>{{ r.skuCode }}</small></td>
                <td data-label="ERP">{{ r.productName }} · {{ r.warehouseName }}<small>{{ r.productCode }}</small></td>
                <td data-label="商城库存">{{ r.mallStock }}</td><td data-label="ERP 可用">{{ r.available }}</td>
                <td data-label="差异"><b :class="{attention:r.difference}">{{ r.difference>0?'+':'' }}{{ r.difference }}</b></td>
                <td v-if="can('erp:inventory:list')"><el-button link type="primary"
                  @click="router.push({path:'/erp/planning',query:{product:r.productId,target:r.warehouseId}})">补货计划</el-button></td>
              </tr>
            </tbody>
          </table>
          <el-pagination :current-page="filters.current" :total="total" :page-size="12" :pager-count="5"
            layout="prev, pager, next" @current-change="submit"/>
        </template>
      </template>
    </div>
    <OperateDialog ref="dialog" @changed="refresh"/>
    <el-drawer v-model="detailOpen" title="订单详情" size="min(460px,100%)" destroy-on-close>
      <el-result v-if="detailError" title="未能载入订单"><template #extra><el-button @click="inspect(detailId)">重试</el-button></template></el-result>
      <OrderTimeline v-else-if="detail" :detail="detail"/>
      <el-skeleton v-else animated :rows="10"/>
    </el-drawer>
  </section>
</template>
