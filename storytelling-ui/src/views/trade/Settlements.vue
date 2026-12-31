<script setup lang="ts">
import { computed, ref, onActivated, onDeactivated, watch } from 'vue'
import { useRoute,useRouter } from 'vue-router'
import { Search, Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { trade, tradeUrl, money, time, type Kind, type Detail, type Order, type OrderPage } from '@/api/trade'
import { can } from '@/utils/permission'
import {validPage} from '@/utils/paging'
import {requestNumber,readError} from '@/utils/feedback'
import SourceTrace from '../accounting/SourceTrace.vue'
import './trade.css'

const route=useRoute(), router=useRouter(), base=`${tradeUrl}/settlements`
const filters=[['','全部往来'],['RECEIVABLE','应收'],['PAYABLE','应付'],['OVERDUE','已逾期'],['REFUND','待退款'],['SETTLED','已结清']]
const rows=ref<Order[]>([]), total=ref(0), current=ref(1)
const kind=ref<Kind>(), state=ref(''), keyword=ref(''), partner=ref<number>()
const loading=ref(false), busy=ref(false), error=ref(''), detail=ref<Detail>()
const amount=ref(0),note=ref(''),posting=ref('')
const payment=requestNumber()
function startPayment(){posting.value='open'}
let original=''
function visit(order:Order){
  original=order.id
  router.push({path:order.kind==='SALE'?'/trade/sales':'/trade/purchases',query:{orderId:order.id,from:'account'}})
}
const summary=ref<{receivable:number;payable:number;overdue:number}>()
const abs=(o:Order)=>Math.abs(Math.round(o.posted*100)-Math.round(o.settled*100))/100
const refund=(o:Order)=>o.posted<o.settled
const receivable=(o:Order)=>(o.kind==='SALE')!==refund(o)
const action=computed(()=>detail.value ? (receivable(detail.value.order)?'收款':'付款')+(refund(detail.value.order)?'（退款）':''):'')
const labels=computed<Record<string,string>>(()=>detail.value?.order.kind==='PURCHASE'?
  {FULFILL:'采购入库',RETURN:'采购退货',SETTLE:'支付货款',REFUND:'收到退款'}:
  {FULFILL:'销售发货',RETURN:'销售退货',SETTLE:'收到货款',REFUND:'退还货款'})
let active=false, sequence=0, detailSeq=0
async function load(){
  const token=++sequence
  loading.value=true
  error.value=''
  try{
    const [page,totals]=await Promise.all([
      trade.get<OrderPage>(base,{current:current.value,kind:kind.value||undefined,keyword:keyword.value,state:state.value,partnerId:partner.value},true),
      trade.get<{receivable:number;payable:number;overdue:number}>(`${tradeUrl}/summary`,undefined,true)
    ])
    if(token!==sequence)return
    const last=validPage(current.value,page.total,20)
    if(last!==current.value){current.value=last;await load();return}
    rows.value=page.records;total.value=page.total;summary.value=totals
  }catch(e){if(token===sequence)error.value=readError(e)}finally{if(token===sequence)loading.value=false}
}
function search(key=state.value){state.value=key;current.value=1;load()}
async function open(id:string){
  const token=++detailSeq
  try{
    const value=await trade.get<Detail>(`${base}/${id}`,undefined,true)
    if(token!==detailSeq)return
    detail.value=value
    amount.value=abs(value.order)
    posting.value=''
    note.value=''
  }catch(e){error.value=readError(e)}
}
async function pay(){
  if(busy.value||!detail.value)return
  const order=detail.value.order
  if(!amount.value||amount.value>abs(order)||!note.value)return ElMessage.warning('请核对本次金额并填写收付款凭据')
  busy.value=true
  try{
    const input={amount:amount.value,refund:refund(order),note:note.value}
    await trade.post(`${base}/${order.id}`,{id:payment.for(order.id,input),...input})
    payment.done()
    posting.value=''
    await Promise.all([open(order.id),load()])
    if(error.value){detail.value=undefined;error.value='保存已成功，可重新加载'}
    else ElMessage.success('已登记核销')
  }catch{/* 拦截器提示错误，保留核销凭据。 */}finally{busy.value=false}
}
function activate(){
  if(!active||route.path!=='/trade/settlements')return
  if(original){open(original);original='';load();return}
  partner.value=Number(route.query.partnerId)||undefined
  kind.value=route.query.kind==='SALE'||route.query.kind==='PURCHASE'?route.query.kind:undefined
  keyword.value=String(route.query.keyword||'')
  search(String(route.query.state||''))
  if(route.query.orderId)open(String(route.query.orderId))
}
function partnerFilter(o:Order){
  partner.value=o.partnerId
  kind.value=o.kind
  keyword.value=''
  detail.value=undefined
  search('')
}
onActivated(()=>{active=true;activate()})
onDeactivated(()=>{active=false;sequence++;detailSeq++;detail.value=undefined;posting.value=''})
watch(()=>route.fullPath,activate)
</script>
<template>
  <section class="trade page" data-testid="settlements">
    <header class="page-header"><h2>往来对账</h2><el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button></header>
    <div class="trade-facts account-summary">
      <div><span class="muted">全部应收（含待收退款）</span><strong>{{summary?money(summary.receivable):'—'}}</strong></div>
      <div><span class="muted">全部应付（含待退货款）</span><strong>{{summary?money(summary.payable):'—'}}</strong></div>
      <div><span class="muted">逾期未结</span><strong :class="{'trade-overdue':summary?.overdue}">{{summary?.overdue??'—'}} 单</strong></div>
    </div>
    <nav class="trade-nav" aria-label="核销状态">
      <button v-for="[key,name] in filters" :key="key" :aria-pressed="key===state" @click="search(key)">{{name}}</button>
    </nav>
    <form class="toolbar" @submit.prevent="search()">
      <el-input class="trade-search" v-model.trim="keyword" placeholder="单号、往来单位或商品" :prefix-icon="Search" clearable @clear="search()"/>
      <el-select v-model="kind" clearable placeholder="全部业务" style="width:160px" @change="partner=undefined;search()">
        <el-option label="采购" value="PURCHASE"/><el-option label="销售" value="SALE"/>
      </el-select>
      <el-button native-type="submit">查询</el-button>
      <el-button @click="partner=undefined;kind=undefined;keyword='';search('')">清空筛选</el-button>
      <el-button v-if="partner" link type="primary" @click="partner=undefined;search()">清除单位筛选</el-button>
      <span class="muted">共 {{total}} 单</span>
    </form>
    <p v-if="error" role="alert">{{error}}</p>
    <el-table v-else :data="rows" v-loading="loading" row-key="id" empty-text="暂无符合条件的履约记录">
      <el-table-column label="往来单位 / 原单" min-width="192">
        <template #default="{row}"><el-button type="primary" link @click="open(row.id)">{{row.partnerName}}</el-button><small class="trade-sub">{{row.orderNo}}</small></template>
      </el-table-column>
      <el-table-column label="业务" width="96"><template #default="{row}">{{row.kind==='SALE'?'销售':'采购'}}{{refund(row)?'退款':''}}</template></el-table-column>
      <el-table-column label="净履约" align="right" min-width="120"><template #default="{row}">{{money(row.posted)}}</template></el-table-column>
      <el-table-column label="净核销" align="right" min-width="120"><template #default="{row}">{{money(row.settled)}}</template></el-table-column>
      <el-table-column label="未结金额" align="right" min-width="153">
        <template #default="{row}"><strong v-if="abs(row)">{{receivable(row)?'应收':'应付'}} {{money(abs(row))}}</strong><span v-else>已结清</span></template>
      </el-table-column>
      <el-table-column label="到期日 / 账龄" min-width="133">
        <template #default="{row}">{{row.dueOn}}<small v-if="row.overdueDays" class="trade-sub trade-overdue">逾期 {{row.overdueDays}} 天</small></template>
      </el-table-column>
      <el-table-column label="操作" width="80" fixed="right"><template #default="{row}"><el-button link type="primary" @click="open(row.id)">对账</el-button></template></el-table-column>
    </el-table>
    <el-pagination v-if="total>20" v-model:current-page="current" :total="total" :page-size="20" :pager-count="5" layout="prev,pager,next" @current-change="load"/>
    <el-drawer v-if="detail" :model-value="true" size="min(760px,100vw)" :title="`对账 · ${detail.order.partnerName}`"
               append-to-body class="trade-detail" @close="detail=undefined;detailSeq++">
      <div class="toolbar">
        <el-button v-if="can(detail.order.kind==='SALE'?'erp:sales:list':'erp:purchase:list')" type="primary" link @click="visit(detail.order)">{{detail.order.orderNo}}</el-button>
        <span v-else>{{detail.order.orderNo}} · 无原单查看权限</span>
        <el-button type="primary" link @click="partnerFilter(detail.order)">查看该单位全部往来</el-button>
      </div>
      <div class="trade-facts">
        <div><span class="muted">净履约</span><strong>{{money(detail.order.posted)}}</strong></div>
        <div><span class="muted">已核销净额</span><strong>{{money(detail.order.settled)}}</strong></div>
        <div><span class="muted">{{abs(detail.order)?`待${action}`:'已结清'}}</span><strong>{{money(abs(detail.order))}}</strong></div>
        <div><span class="muted">到期日</span><strong>{{detail.order.dueOn}}</strong></div>
      </div>
      <SourceTrace v-if="['cost','voucher','cash'].every(k=>can('erp:accounting:'+k))" :key="detail.order.id" :id="detail.order.id" :posted="detail.order.posted" :settled="detail.order.settled"/>
      <h3>收发与核销流水</h3>
      <div class="trade-mobile-lines">
        <p v-if="!detail.entries?.length" class="muted">暂无收发与核销记录</p>
        <article v-for="entry in detail.entries" :key="entry.id">
          <div>{{labels[entry.eventType]}} <b>{{money(entry.amount)}}</b></div>
          <small class="muted">{{time(entry.createdAt)}} · {{entry.actor}}</small>
          <small v-if="entry.note" class="trade-sub">{{entry.note}}</small>
        </article>
      </div>
      <el-table class="trade-desktop-lines" :data="detail.entries" empty-text="暂无收发与核销记录">
        <el-table-column label="时间" width="161"><template #default="{row}">{{time(row.createdAt)}}</template></el-table-column>
        <el-table-column label="业务" width="107"><template #default="{row}">{{labels[row.eventType]}}</template></el-table-column>
        <el-table-column label="金额" width="115" align="right"><template #default="{row}">{{money(row.amount)}}</template></el-table-column>
        <el-table-column label="经办人" prop="actor" width="100"/>
        <el-table-column label="凭据 / 备注" prop="note" min-width="140"/>
      </el-table>
      <template #footer>
        <el-button v-if="can('erp:settlement:post')&&abs(detail.order)" type="primary" @click="startPayment">登记{{action}}</el-button>
      </template>
    </el-drawer>
    <el-dialog v-if="posting&&detail" :model-value="true" :title="`登记${action}`" width="min(460px,96vw)" append-to-body
               :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy" @close="posting=''">
      <p>{{detail.order.partnerName}} · 未结 {{money(abs(detail.order))}}</p>
      <el-form label-position="top">
        <el-form-item label="本次核销（元）" required>
          <el-input-number v-model="amount" :min="0.01" :max="abs(detail.order)" :precision="2" :controls="false" data-testid="settle-amount"/>
        </el-form-item>
        <el-form-item label="收付款凭据或备注" required>
          <el-input v-model.trim="note" maxlength="200" placeholder="填写实际收付的凭证号或备注"/>
        </el-form-item>
      </el-form>
      <p class="muted">仅登记已发生的收付款，不发起资金转账。</p>
      <template #footer>
        <el-button :disabled="busy" @click="posting=''">取消</el-button>
        <el-button type="primary" :loading="busy" @click="pay">确认核销</el-button>
      </template>
    </el-dialog>
  </section>
</template>
<style scoped>
.account-summary{padding:0 0 14px}
.account-summary strong{font-size:clamp(21px,2vw,28px);font-variant-numeric:tabular-nums}
</style>
