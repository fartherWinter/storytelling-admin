<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { can } from '@/utils/permission'
import { get, post, planningUrl, type Origin, type Product, type Warehouse, type Day } from '@/api/chronos'
import { dateAt, readSnapshot, summarize, type Snapshot } from './demand'

const props = defineProps<{ product?:Product; target?:Warehouse; days:Day[]; historical:boolean }>()
const emit = defineEmits<{ apply:[values:number[], origin:Origin] }>()
type Mapping={id:number;skuCode:string;skuName:string;effectiveFrom:string;completeFrom:string;effectiveTo?:string;active:number}
type Sku={id:number;skuCode:string;skuName:string;productName:string;earliest:string}
const mappings = ref<Mapping[]>([])
const skus = ref<Sku[]>([])
const today = new Date().toISOString().slice(0,10)
const selected = ref<number>()
const creating = ref(false)
const pending = ref(false)
const form = ref<{skuId?:number; effectiveFrom:string; completeFrom:string; effectiveTo:string}>({
  effectiveFrom:today,completeFrom:today,effectiveTo:''
})
const context = computed(()=>({productId:props.product?.productId,targetId:props.target?.id}))
async function reload(){
  if(!props.product || !props.target) return
  mappings.value=await get<Mapping[]>(`${planningUrl}/mappings`,context.value)
  selected.value=mappings.value.find(m=>m.active)?.id
}
async function search(keyword=''){
  skus.value=await get<Sku[]>(`${planningUrl}/skus`,{keyword})
}
async function perform(operation:()=>Promise<void>){
  pending.value=true
  error.value=''
  try {await operation()} catch(e){error.value=(e as Error).message}
  finally{pending.value=false}
}
onMounted(()=>perform(reload))
async function online(){
  snapshot.value=undefined
  await perform(async()=>{
    snapshot.value=await get<Snapshot>(`${planningUrl}/snapshot`,{...context.value,mappingId:selected.value})
    edits.value=week.value.slice()
  })
}
function create(){
  if(!form.value.skuId||!form.value.effectiveFrom||!form.value.completeFrom) return ElMessage.warning('请选择 SKU 并填写日期')
  perform(async()=>{
    await post(`${planningUrl}/mappings`,{...form.value,effectiveTo:form.value.effectiveTo||null,
      productId:props.product?.productId,warehouseId:props.target?.id})
    creating.value=false
    snapshot.value=undefined
    await reload()
    ElMessage.success('映射已保存')
  })
}
async function end(m:Mapping){
  const answer=await ElMessageBox.prompt(`${m.skuCode} 从指定日期起停止计入。`,'结束需求映射',{
    inputValue:dateAt(today,1),inputValidator:v=>/^\d{4}-\d{2}-\d{2}$/.test(v)&&v>m.effectiveFrom&&v>=today||'请填写有效的结束日 YYYY-MM-DD'
  }).catch(()=>null)
  if(answer) await perform(async()=>{
    await post(`${planningUrl}/mappings/${m.id}/end`,{until:answer.value})
    snapshot.value=undefined
    await reload()
  })
}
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
    delete snapshot.value.mappingId
    edits.value = week.value.slice()
  } catch { error.value='无法读取快照，请核对件数、日期和配对周。手填需求已保留。' }
}
function confirm(s:Snapshot) {
  emit('apply',edits.value,{kind:s.mappingId?'ONLINE':s.source==='sample'?'SAMPLE':'FILE',
    skuCode:s.skuCode,mappingId:s.mappingId,cutoff:s.cutoff,original:week.value})
}
</script>
<template>
  <section class="demand">
    <div class="ch-heading"><strong>{{ product?.productName }} · {{ target?.warehouseName }}</strong>
      <el-button v-if="can('erp:planning:map')" link type="primary" @click="creating=!creating; if(creating) perform(()=>search())">{{ creating?'收起映射':'管理映射' }}</el-button>
    </div>
    <div v-if="creating" class="map-form">
      <div v-for="m in mappings" :key="m.id" class="ch-row">
        <span>{{ m.skuCode }} · {{ m.effectiveFrom }} 至 {{ m.effectiveTo || '长期' }}</span>
        <el-button v-if="!m.effectiveTo || m.effectiveTo>today" link @click="end(m)">结束映射</el-button>
      </div>
      <el-select v-model="form.skuId" filterable remote :remote-method="search" placeholder="查找启用的件装 SKU">
        <el-option v-for="s in skus" :key="s.id" :value="s.id" :label="`${s.skuCode} · ${s.productName} / ${s.skuName}`"/>
      </el-select>
      <div class="ch-pair">
        <label>生效日<input class="ch-select" type="date" v-model="form.effectiveFrom"/></label>
        <label>连续采集首日<input class="ch-select" type="date" v-model="form.completeFrom"/></label>
        <label>结束日（不含，可留空）<input class="ch-select" type="date" v-model="form.effectiveTo"/></label>
      </div>
      <p class="ch-muted">仅填写可核实的日期。SKU 创建次日前一律标记为未知，同一个 SKU 的映射区间不得重叠。</p>
      <el-button type="primary" :loading="pending" @click="create">保存映射</el-button>
    </div>
    <div class="ch-action">
      <select class="ch-select" aria-label="需求映射" v-model="selected" @change="snapshot=undefined">
        <option v-if="!selected" :value="undefined">暂无生效映射</option>
        <option v-for="m in mappings.filter(row=>row.active)" :key="m.id" :value="m.id">{{ m.skuCode }} · {{ m.skuName }}</option>
      </select>
      <el-button type="primary" :disabled="!selected" :loading="pending" @click="online">读取 56 天实付</el-button>
    </div>
    <p class="ch-muted">按支付日汇总单个 SKU，退款另计。也可选择 JSON 快照，仅替换调入仓需求。</p>
    <input aria-label="销量快照" type="file" accept="application/json,.json" :disabled="pending" @change="load"/>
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
.map-form { padding:14px; margin-bottom:18px; background:#f6f8fc }
.map-form .ch-pair { margin-top:14px }
.map-form label { min-width:0; font-size:13px }
.ch-action select { flex:1; min-width:140px }
summary { cursor:pointer; color:#2f50cf; padding:8px 0 }
</style>
