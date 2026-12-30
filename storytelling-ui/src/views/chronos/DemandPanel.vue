<script setup lang="ts">
import { computed, ref } from 'vue'
import type { Product, Warehouse, Day } from '@/api/chronos'
import { dateAt, readSnapshot, summarize, type Snapshot } from './demand'

const props = defineProps<{ product?:Product; target?:Warehouse; days:Day[]; historical:boolean }>()
const emit = defineEmits<{ apply:[values:number[], origin:string] }>()
const snapshot = ref<Snapshot>()
const error = ref('')
const edits = ref<number[]>([])
const week = computed(()=>snapshot.value?.sales.slice(-7) ?? [])
const report = computed(()=>snapshot.value && summarize(snapshot.value))
const blocked = computed(()=>{
  const s = snapshot.value
  if (!s) return error.value
  if (s.productCode!==props.product?.productCode || s.warehouseCode!==props.target?.warehouseCode ||
      !['件','pcs'].includes(props.product.unit?.toLowerCase() ?? '')) return '商品、单位或调入仓不匹配，请核对映射。'
  if (props.historical || s.cutoff!==new Date().toISOString().slice(0,10)) return '只可查看回测。请在最新库存使用截止到今天的快照。'
  if (week.value.includes(-1)) return '最近一周有未知数据，已保留手填需求。'
  if (edits.value.some(n=>!Number.isInteger(n) || n<0 || n>2147483647)) return '修订件数须为非负整数。'
  return ''
})
async function load(event:Event) {
  const file = (event.target as HTMLInputElement).files?.[0]
  snapshot.value = undefined
  error.value = ''
  if (!file) return
  try {
    snapshot.value = readSnapshot(await file.text())
    edits.value = week.value.slice()
  } catch { error.value='无法读取快照，请核对件数、日期和配对周。手填需求已保留。' }
}
function confirm(s:Snapshot) {
  const source = s.source==='sample'?'演示样例':'商城实付'
  emit('apply',edits.value,`${source} ${s.skuCode} · ${s.warehouseCode} 仓 · ${dateAt(s.cutoff,-7)} 至 ${dateAt(s.cutoff,-1)} · 原值 ${week.value.join('、')} 件`)
}
</script>
<template>
  <section class="demand">
    <p>选择按支付日汇总的 JSON 快照。确认后仅替换调入仓七天需求，其他输入保持原值。</p>
    <input aria-label="销量快照" type="file" accept="application/json,.json" @change="load"/>
    <p v-if="blocked" role="alert" class="ch-risk">{{ blocked }}</p>
    <template v-if="snapshot && report">
      <h3>{{ snapshot.source==='sample'?'演示样例':'商城实付' }} · {{ snapshot.skuCode }}</h3>
      <p>{{ snapshot.productCode }} → {{ snapshot.warehouseCode }} 仓 · 件<br>
        映射自 {{ snapshot.effectiveFrom }} 生效，{{ snapshot.completeFrom }} 起完整采集。</p>
      <p class="ch-muted">按上周同日试算。缺货可能压低销量，「未知」不等于零。</p>
      <table class="ch-table">
        <thead><tr><th>支付日</th><th>实付</th><th>预测日</th><th>原填</th><th>修订</th></tr></thead>
        <tbody><tr v-for="(n,i) in week" :key="i">
          <td>{{ dateAt(snapshot.cutoff,i-7).slice(5) }}</td><td>{{ n===-1?'未知':n }}</td>
          <td>{{ dateAt(snapshot.cutoff,i).slice(5) }}</td><td>{{ days[i].targetDemand }}</td>
          <td><input v-if="n>=0" class="ch-select" type="number" min="0" v-model.number="edits[i]" :aria-label="`第${i+1}天修订件数`"/></td>
        </tr></tbody>
      </table>
      <el-button type="primary" :disabled="!!blocked" @click="confirm(snapshot)">确认替换目标仓需求</el-button>
      <h3>滚动回测 · {{ snapshot.warehouseCode }} 仓</h3>
      <p>{{ report.pairs }} 周配对，剔除 {{ 4-report.pairs }} 周。每周从零库存开始，首日按本周预测总量调入。</p>
      <table v-if="report.pairs" class="ch-table" aria-label="回测汇总">
        <thead><tr><th>方法</th><th>日均绝对误差</th><th>偏差</th><th>缺货</th><th>余量</th></tr></thead>
        <tbody><tr v-for="row in report.rows" :key="row.label">
          <th>{{ row.label }}</th><td>{{ (row.error/(7*report.pairs)).toFixed(2) }}</td>
          <td>{{ row.bias>0?'+':'' }}{{ row.bias }}</td><td>{{ row.shortage }}</td><td>{{ row.remaining }}</td>
        </tr></tbody>
      </table>
      <p class="ch-muted">单位为件。偏差为预测减实付，正数为高估。偏差、缺货和周末余量按周累加。</p>
      <p>{{ report.reason ? `${report.reason}，保留上周同日。` : '四周均值达到试验门槛：日均误差下降至少 10%，缺货未增加。建议复核后再切换。' }}</p>
      <p v-if="report.regressions.length" class="ch-risk">四周均值在以下周次缺货更多：{{ report.regressions.map(w=>w.start).join('、') }}。</p>
      <p v-if="snapshot.source==='sample'" class="ch-risk">模拟数据仅验证计算，不能证明实际收益。</p>
      <details v-if="report.pairs"><summary>逐周明细</summary>
        <table class="ch-table">
          <thead><tr><th>周起始</th><th>参考周数</th><th>日均误差</th><th>偏差</th><th>缺货</th><th>余量</th></tr></thead>
          <tbody><tr v-for="s in snapshot.scores" :key="s.start+s.historyWeeks">
            <td>{{ s.start }}</td><td>{{ s.historyWeeks }}</td><td>{{ (s.absoluteError/7).toFixed(2) }}</td>
            <td>{{ s.bias }}</td><td>{{ s.shortage }}</td><td>{{ s.remaining }}</td>
          </tr></tbody>
        </table>
      </details>
    </template>
  </section>
</template>
<style scoped>
.demand { overflow-wrap:anywhere }
.demand h3 { margin:24px 0 8px }
.demand p { margin:10px 0 }
input[type=file] { max-width:100% }
input[type=number] { width:68px }
summary { cursor:pointer; color:#056c60; padding:8px 0 }
</style>
