<script setup lang="ts">
import { computed } from 'vue'
import { actions, kindLabels, orderLabels, stateLabels, stamp, yuan, type Detail } from '@/api/mall'

const props = defineProps<{ detail:Detail }>()
const order = computed(() => props.detail.order)
const timeline = computed(() => {
  const o = order.value
  const rows = [{name:'提交订单', at:o.createdAt, note:`${o.skuName} × ${o.quantity} · ${yuan(o.amount)}`}]
  if (o.paidAt) rows.push({name:'模拟支付成功', at:o.paidAt, note:`实付 ${yuan(o.paid)}`})
  if (o.shippedAt && !props.detail.events.some(e => e.action === 'SHIP')) {
    rows.push({name:'已发货', at:o.shippedAt, note:'历史订单未登记运单'})
  }
  if (o.receivedAt) rows.push({name:'买家收货', at:o.receivedAt, note:''})
  for (const e of props.detail.events) {
    const notes = [e.action === 'OPEN' && e.kind ? kindLabels[e.kind] : '',
      e.carrier && `${e.carrier} · ${e.trackingNo}`, e.refundRef && `${yuan(e.amount)} · 凭证 ${e.refundRef}`,
      e.memo, `员工 #${e.actor}`]
    rows.push({name:actions[e.action] + (e.caseId ? ` · 售后 #${e.caseId}` : ''),
      at:e.createdAt, note:notes.filter(Boolean).join(' / ')})
  }
  return rows.sort((a,b) => a.at.localeCompare(b.at))
})
</script>
<template>
  <section data-testid="mall-timeline">
    <h3>{{ order.productName }}</h3>
    <p class="muted">{{ order.orderNo }}</p>
    <dl>
      <dt>订单状态</dt><dd>{{ order.status === 1 && order.caseState ? '已付款' : orderLabels[order.status] }}</dd>
      <template v-if="order.caseState"><dt>售后状态</dt><dd>{{ stateLabels[order.caseState] }}</dd></template>
      <dt>规格</dt><dd>{{ order.skuName }} · {{ order.skuCode }}</dd>
      <dt>单价 × 数量</dt><dd>{{ yuan(order.unitPrice) }} × {{ order.quantity }}</dd>
      <dt>订单金额</dt><dd>{{ yuan(order.amount) }}</dd>
      <dt>支付记录</dt><dd>{{ order.paidAt ? `模拟支付 · ${yuan(order.paid)}` : '未支付' }}</dd>
      <dt v-if="order.caseState==='REFUNDED'">退款登记</dt><dd v-if="order.caseState==='REFUNDED'">{{ yuan(order.refund) }}</dd>
    </dl>
    <h3>订单动态</h3>
    <el-timeline>
      <el-timeline-item v-for="(event,i) in timeline" :key="i" :timestamp="stamp(event.at)" :type="i===timeline.length-1?'primary':undefined">
        <strong>{{ event.name }}</strong>
        <p v-if="event.note">{{ event.note }}</p>
      </el-timeline-item>
    </el-timeline>
  </section>
</template>
<style scoped>
section { overflow-wrap:anywhere }
h3 { margin:0 0 12px }
dl { display:grid;grid-template-columns:92px 1fr;gap:14px;padding:20px 0;border-block:1px solid #e2e7ef;margin-bottom:24px }
dd { margin:0;text-align:right }
dt,p { color:#566275 }
p { margin:6px 0 }
.el-timeline { padding:12px 0 0 4px }
</style>
