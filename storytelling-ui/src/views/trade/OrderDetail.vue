<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter,useRoute } from 'vue-router'
import {requestNumber} from '@/utils/feedback'
import { ElMessage } from 'element-plus'
import { can } from '@/utils/permission'
import { trade, orderUrl, time, names, money, type Detail, type Movement, type Order, type TradeLine } from '@/api/trade'
import PartnerHistory from './PartnerHistory.vue'

const props=defineProps<{detail:Detail}>()
const emit=defineEmits<{close:[];edit:[];change:[id:string];open:[id:string]}>()
const router=useRouter()
const route=useRoute(),request=requestNumber()
const order=computed(()=>props.detail.order)
const purchase=order.value.kind==='PURCHASE'
const title=purchase?'采购':'销售'
const fulfillment=purchase?'收货入库':'发货出库'
const mine=computed(()=>props.detail.mine&&can('erp:trade:edit'))
const url=computed(()=>`${orderUrl(order.value.kind)}/${order.value.id}`)
const options:Record<string,string>={approve:'审核通过',reject:'驳回单据',fulfill:fulfillment,return:`${title}退货`,close:'关闭剩余订单'}
const tab=ref('lines'), mode=ref(''), note=ref(''), busy=ref(false), error=ref('')
const selected=ref<Movement>(), quantities=ref<Record<number,number>>({})
const preview=computed(()=>props.detail.lines.reduce((s,l)=>s+Math.round(l.price*100)*(quantities.value[l.id]||0),0)/100)
const available=computed(()=>props.detail.lines.filter(l=>mode.value==='return'?selected.value?.lineId===l.id:l.fulfilled<l.quantity))
const maximum=(l:TradeLine)=>mode.value==='return'?selected.value?.returnable||0:l.quantity-l.fulfilled
const historical=(snapshot:string):Order&{lines:TradeLine[]}=>JSON.parse(snapshot)
function prepare(action:string,row?:Movement){
  mode.value=action
  selected.value=row
  quantities.value=Object.fromEntries(available.value.map(l=>[l.id,maximum(l)]))
  note.value=''
  error.value=''
}
async function run(action:string){
  if(busy.value)return
  if(['return','reject','close'].includes(action)&&!note.value.trim())return ElMessage.warning('请填写原因')
  const revision=order.value.revision
  let path=`${revision}/${action}`, data:object={}
  if(action==='approve'||action==='reject'){path=`${revision}/decision`;data={approved:action==='approve',comment:note.value}}
  if(action==='close'){path='close';data={revision,note:note.value}}
  if(action==='fulfill'||action==='return'){
    const lines=available.value.filter(l=>quantities.value[l.id]>0).map(l=>({lineId:l.id,quantity:quantities.value[l.id],originalNo:selected.value?.businessNo}))
    if(!lines.length)return ElMessage.warning('至少选择一行并填写数量')
    const input={revision,lines,note:note.value}
    path=action;data={id:request.for(url.value+'/'+path,input),...input}
  }
  busy.value=true
  error.value=''
  try{
    const result=await trade.post<Order>(`${url.value}/${path}`,data)
    request.done()
    mode.value=''
    ElMessage.success(`${result.orderNo} · ${names[result.state]}`)
    emit('change',result.id)
  }catch{/* 原样保留本次输入供重试。 */}
  finally{busy.value=false}
}
</script>
<template>
  <el-drawer :model-value="true" append-to-body class="trade-detail" :title="`${title}单 ${order.orderNo}`" size="min(850px,100vw)"
             :close-on-click-modal="!busy" :close-on-press-escape="!busy" :show-close="!busy" @close="emit('close')">
    <div class="toolbar">
      <el-button v-if="route.query.from==='account'||route.query.from==='risk'" link type="primary" @click="router.back()">返回{{route.query.from==='account'?'往来对账':'经营推演'}}</el-button>
      <span class="status-chip" :data-state="order.state">{{names[order.state]}}</span>
      <span class="muted">第 {{order.revision}} 版 · {{time(order.createdAt)}}</span>
      <el-button link type="primary" @click="emit('change',order.id)">刷新单据</el-button>
    </div>
    <div class="trade-facts">
      <div><span class="muted">{{purchase?'供应商':'客户'}}</span><strong>{{order.partnerName}}</strong></div>
      <div><span class="muted">计划{{purchase?'到货':'发货'}}</span><strong>{{order.deliveryOn}}</strong></div>
      <div><span class="muted">{{purchase?'付款':'收款'}}到期</span><strong>{{order.dueOn}}</strong></div>
      <div><span class="muted">订单金额</span><strong>{{money(order.total)}}</strong></div>
      <div><span class="muted">净履约金额</span><strong>{{money(order.posted)}}</strong></div>
    </div>
    <p v-if="order.reason">{{order.reason}}</p>
    <p v-if="order.closeNote">关闭原因：{{order.closeNote}}</p>
    <p v-if="order.state==='REJECTED'" class="trade-overdue">驳回原因：{{detail.reviews[0]?.comment}}</p>
    <el-tabs v-model="tab">
      <el-tab-pane label="商品明细" name="lines">
        <div class="trade-mobile-lines">
          <article v-for="line in detail.lines" :key="line.id">
            <strong>{{line.productName}}</strong>
            <small class="trade-sub">{{line.productCode}} · {{line.warehouseName}}</small>
            <div>{{line.quantity}} {{line.unit}} × {{money(line.price)}} <b>{{money(line.price*line.quantity)}}</b></div>
            <small class="muted">{{purchase?'已收':'已发'}} {{line.fulfilled}}　已退 {{line.returned}}</small>
          </article>
        </div>
        <el-table class="trade-desktop-lines" :data="detail.lines" row-key="id">
          <el-table-column label="商品" min-width="160">
            <template #default="{row}">{{row.productName}}<small class="trade-sub">{{row.productCode}} · {{row.unit}}</small></template>
          </el-table-column>
          <el-table-column label="仓库" prop="warehouseName" min-width="94"/>
          <el-table-column label="单价" width="104" align="right"><template #default="{row}">{{money(row.price)}}</template></el-table-column>
          <el-table-column label="订货量" prop="quantity" width="84" align="right"/>
          <el-table-column :label="purchase?'已收':'已发'" prop="fulfilled" width="82" align="right"/>
          <el-table-column label="已退" prop="returned" width="74" align="right"/>
          <el-table-column label="小计" width="115" align="right"><template #default="{row}">{{money(row.price*row.quantity)}}</template></el-table-column>
        </el-table>
        <p class="muted">{{purchase?'确认收货时增加库存并登记应付。':'确认发货时扣减库存并登记应收，审核通过不预占库存。'}}退货从原收发记录发起。</p>
        <el-button v-if="can('erp:settlement:list')&&detail.movements.length" type="primary" link
                   @click="router.push({path:'/trade/settlements',query:{orderId:order.id}})">核对往来明细</el-button>
      </el-tab-pane>
      <el-tab-pane :label="`收发与退货 · ${detail.movements.length}`" name="history">
        <el-table :data="detail.movements" empty-text="暂无收发记录">
          <el-table-column label="库存业务号" min-width="223">
            <template #default="{row}"><small>{{row.businessNo}}</small><small v-if="row.originalNo" class="trade-sub">原单 {{row.originalNo}}</small></template>
          </el-table-column>
          <el-table-column label="商品 / 仓库" min-width="124">
            <template #default="{row}">{{row.productName}}<small class="trade-sub">{{row.warehouseName}} · {{row.originalNo?'退货':fulfillment}}</small></template>
          </el-table-column>
          <el-table-column label="数量 / 金额" width="118" align="right">
            <template #default="{row}">{{row.quantity}}<small class="trade-sub">{{money(row.amount)}}</small></template>
          </el-table-column>
          <el-table-column label="操作记录" min-width="162">
            <template #default="{row}">{{row.actor}} · {{row.note}}<small class="trade-sub">{{time(row.createdAt)}}</small></template>
          </el-table-column>
          <el-table-column v-if="can('erp:trade:fulfill')" label="操作" width="92" fixed="right">
            <template #default="{row}"><el-button v-if="!row.originalNo&&row.returnable" link type="primary" @click="prepare('return',row)">退货</el-button>
              <small v-else-if="!row.originalNo">已退完</small></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
      <el-tab-pane label="审核记录" name="review">
        <el-empty v-if="!detail.reviews.length" description="尚未提审" :image-size="64"/>
        <details v-for="r in detail.reviews" :key="r.revision" class="revision">
          <summary>第 {{r.revision}} 版 · {{names[r.state]}} · {{time(r.submittedAt)}} {{r.reviewer||''}} {{r.comment||''}}</summary>
          <p>{{historical(r.snapshot).partnerName}} · 交付 {{historical(r.snapshot).deliveryOn}} · 到期 {{historical(r.snapshot).dueOn}} · {{money(historical(r.snapshot).total)}}</p>
          <p v-for="l in historical(r.snapshot).lines" :key="l.id">{{l.productName}} · {{l.warehouseName}} · {{l.quantity}} × {{money(l.price)}}</p>
        </details>
      </el-tab-pane>
      <el-tab-pane :label="purchase?'供应商表现':'客户交易'" name="partner">
        <PartnerHistory :purchase="purchase" :data="detail.history" @open="tab='lines';emit('open',$event)"/>
        <template v-if="detail.followups">
          <h3>客户跟进</h3>
          <p v-for="(f,i) in detail.followups" :key="i">{{f.content}} <small class="trade-sub">{{f.person}} · {{time(f.atTime)}}</small></p>
          <el-button link type="primary" @click="router.push({path:'/erp/customer',query:{customerId:order.partnerId}})">查看客户档案</el-button>
        </template>
      </el-tab-pane>
    </el-tabs>
    <p v-if="error&&!mode" role="alert">{{error}}</p>
    <template #footer>
      <div class="trade-actions">
        <template v-if="mine&&['DRAFT','REJECTED'].includes(order.state)">
          <el-button @click="emit('edit')">{{order.state==='REJECTED'?'修订单据':'编辑草稿'}}</el-button>
        </template>
        <el-button v-if="mine&&['DRAFT','REJECTED','APPROVED','PARTIAL'].includes(order.state)" @click="prepare('close')">关闭订单</el-button>
        <el-button v-if="mine&&['DRAFT','SUBMITTED'].includes(order.state)" :loading="busy" type="primary" @click="run('submit')">
          {{order.state==='DRAFT'?'提交审核':'重试提审'}}
        </el-button>
        <el-button v-if="['PENDING','SUBMITTED'].includes(order.state)&&(mine||can('erp:trade:review')||can('erp:trade:fulfill'))" :loading="busy" @click="run('sync')">同步审核状态</el-button>
        <template v-if="!detail.mine&&can('erp:trade:review')&&order.state==='PENDING'">
          <el-button @click="prepare('reject')">驳回</el-button><el-button type="primary" @click="prepare('approve')">审核通过</el-button>
        </template>
        <el-button v-if="can('erp:trade:fulfill')&&['APPROVED','PARTIAL'].includes(order.state)" type="primary" @click="prepare('fulfill')">{{fulfillment}}</el-button>
      </div>
    </template>
  </el-drawer>
  <el-dialog v-if="mode" :model-value="true" :title="options[mode]" width="min(590px,96vw)" append-to-body
             :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy" @close="mode=''">
    <p style="overflow-wrap:anywhere">{{order.orderNo}} · {{order.partnerName}} · {{money(order.total)}}</p>
    <template v-if="mode==='fulfill'||mode==='return'">
      <p v-if="selected" class="muted" style="overflow-wrap:anywhere">原单 {{selected.businessNo}}</p>
      <div v-for="line in available" :key="line.id" class="movement-row">
        <div>{{line.productName}} · {{line.warehouseName}}
          <small class="trade-sub">{{mode==='return'?'可退':'剩余'}} {{maximum(line)}} {{line.unit}} · {{money(line.price)}} / {{line.unit}}</small>
        </div>
        <el-input-number v-model="quantities[line.id]" :min="0" :max="maximum(line)" :precision="0" :controls="false"
                         :aria-label="line.productName" style="width:110px" data-testid="trade-move-qty"/>
      </div>
      <p>本次{{(purchase===(mode==='fulfill'))?'入库':'出库'}} · <strong>{{money(preview)}}</strong>，确认后更新实际库存和往来账。</p>
    </template>
    <p v-if="mode==='close'" class="muted">关闭后停止剩余收发，保留已履约的库存和往来，仍可按原单退货。</p>
    <el-input v-model.trim="note" :placeholder="['approve','fulfill'].includes(mode)?'填写备注（选填）':'请填写原因（必填）'" type="textarea" maxlength="200"/>
    <p v-if="error" role="alert">{{error}}</p>
    <template #footer>
      <el-button :disabled="busy" @click="mode=''">取消</el-button>
      <el-button type="primary" :loading="busy" @click="run(mode)">确认{{options[mode]}}</el-button>
    </template>
  </el-dialog>
</template>
<style scoped>
.revision{padding:16px 0;border-bottom:1px solid var(--line);overflow-wrap:anywhere}
.revision summary{cursor:pointer}
.movement-row{display:flex;justify-content:space-between;align-items:center;gap:12px;padding:15px 0;border-top:1px solid var(--line)}
</style>
