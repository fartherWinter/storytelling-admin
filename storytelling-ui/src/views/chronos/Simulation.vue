<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { can } from '@/utils/permission'
import { get, post, planUrl, type Frame, type Warehouse, type Branch, type Comparison, type Plan, type Day, type Actual, type Product } from '@/api/chronos'
import DemandPanel from './DemandPanel.vue'
import StockChart from './StockChart.vue'
import StockReview from './StockReview.vue'
import { reconcile } from './reconcile'

const props = defineProps<{ productId:number; product?:Product; latest:number; frame:Frame; warehouses:Warehouse[]; retry?:Plan }>()
const emit = defineEmits<{ plans:[]; latest:[]; seek:[version:number] }>()
const sourceId = ref(props.retry?.request.warehouseId ?? props.warehouses[0]?.id)
const targetId = ref(props.retry?.request.targetWarehouseId ?? props.warehouses[1]?.id)
const days = ref<Day[]>(Array.from({length:7},(_,i)=>({
  sourceDemand:i===4?45:0, targetDemand:i===2?30:0, sourceIn:0, targetIn:0
})))
const fields = ['sourceIn','sourceDemand','targetIn','targetDemand'] as const
const choices = ref(props.retry ? String(props.retry.request.quantity) : '20, 30, 40')
const comparison = ref<Comparison>()
const importing = ref(false)
const origin = ref('')
const fresh = ref(false)
const stress = ref<Comparison[]>([])
const labels = ['正常','延迟','增长']
const stressRows = computed(()=>stress.value.length ? stress.value[0].branches.map(({result:{quantity}})=>{
  const results = stress.value.map(s=>s.branches.find(b=>b.result.quantity===quantity)!.result)
  const worst = Math.max(...results.map(r=>r.shortage))
  return { quantity, results, worst:worst ? labels.filter((_,i)=>results[i].shortage===worst).join('、') : '均满足' }
}) : [])
const review = ref<{revision:number; quantity:number; days:ReturnType<typeof reconcile>}>()
const reviewing = ref(false)
const saved = ref<{id:string;revision:number;createdAt:string}[]>([])
const busy = ref(false)
const source = computed(()=>props.warehouses.find(x=>x.id===sourceId.value)?.warehouseName)
const target = computed(()=>props.warehouses.find(x=>x.id===targetId.value)?.warehouseName)
const current = computed(()=>({ productId:props.productId, revision:props.frame.revision,
  assumptions:{ sourceId:sourceId.value, targetId:targetId.value, days:days.value } }))
const matches = computed(()=>{
  const saved = comparison.value?.input
  if (!saved || saved.productId !== props.productId || saved.revision !== props.frame.revision) return false
  const spec = saved.assumptions
  return spec.sourceId === sourceId.value && spec.targetId === targetId.value &&
    spec.days.every((day,i)=>fields.every(key=>day[key] === days.value[i][key]))
})
const historical = computed(()=>props.frame.revision!==props.latest || (comparison.value?.latest ?? 0)>props.latest)
function applyDemand(values:number[], note:string) {
  days.value.forEach((day,i)=>day.targetDemand=values[i])
  comparison.value = undefined
  stress.value = []
  origin.value = note
  importing.value = false
}
async function inspect(scenario:Comparison, branch:Branch) {
  const { frame, warehouses } = props
  const days = await get<Actual[]>(`/erp/simulations/${scenario.id}/branches/${branch.id}/review`)
  review.value = {
    revision:frame.revision, quantity:branch.result.quantity,
    days:reconcile(days, branch.result, frame, scenario.input.assumptions, warehouses)
  }
  reviewing.value = true
}
const scenarioLabel = (id:string)=>sessionStorage.getItem(`chronos:label:${id}`)
async function list() { saved.value = await get('/erp/simulations', { productId:props.productId }) }
onMounted(list)
async function restore(id:string) {
  const data = await get<Comparison>(`/erp/simulations/${id}/compare`)
  fresh.value = false
  stress.value = []
  origin.value = sessionStorage.getItem(`chronos:origin:${id}`) ?? ''
  sourceId.value = data.input.assumptions.sourceId
  targetId.value = data.input.assumptions.targetId
  days.value = data.input.assumptions.days.map(d=>({...d}))
  choices.value = data.branches.map(b=>b.result.quantity).filter(Boolean).sort((a,b)=>a-b).join(', ')
  emit('seek', data.input.revision)
  comparison.value = data
}
async function simulate(inputs:Day[], amounts:number[], label:string) {
  let data = await post<Comparison>('/erp/simulations',{ ...current.value,
    assumptions:{ ...current.value.assumptions, days:inputs } })
  if (label) sessionStorage.setItem(`chronos:label:${data.id}`,label)
  if (origin.value) sessionStorage.setItem(`chronos:origin:${data.id}`,origin.value)
  for (const quantity of amounts) {
    data = await post<Comparison>(`/erp/simulations/${data.id}/branches`,{ quantity })
  }
  return data
}
async function run(pressure:boolean) {
  const amounts = [...new Set(choices.value.trim().split(/[,，\s]+/).map(Number))]
  if (!amounts.length || amounts.length>8 || amounts.some(q=>!Number.isInteger(q)||q<=0||q>2147483647))
    return ElMessage.warning('请填写 1 到 8 个正整数，用逗号分隔')
  if (sourceId.value===targetId.value || days.value.some(d=>fields.some(k=>!Number.isInteger(d[k])||d[k]<0||d[k]>2147483647)))
    return ElMessage.warning('请选择不同仓库，填写非负整数')
  const growth = days.value.map(d=>({...d,targetDemand:Math.ceil(d.targetDemand*6/5)}))
  if (pressure && growth.some(d=>d.targetDemand>2147483647)) return ElMessage.warning('增长后需求超出件数范围')
  busy.value = true
  fresh.value = false
  stress.value = []
  try {
    const normal = await simulate(days.value, amounts,pressure?'压力 · 正常':origin.value?'订单需求':'')
    comparison.value = normal
    if (pressure) {
      const delay = days.value.map((day,i)=>({...day,targetIn:days.value[i-2]?.targetIn ?? 0}))
      stress.value = [normal, await simulate(delay, amounts,'压力 · 延迟'), await simulate(growth, amounts,'压力 · 增长')]
    } else {
      fresh.value = true
    }
  } finally { busy.value = false; await list() }
}
async function draft(branch:Branch) {
  const answer = await ElMessageBox.prompt(`${source.value} → ${target.value} · ${branch.result.quantity} 件`,
    '创建真实调拨草稿', { inputValue:'七日需求补货', inputValidator:v=>!!v?.trim()&&v.length<=200||'请填写原因（最多 200 字）' }).catch(()=>null)
  if (!answer) return
  await post(planUrl,{ businessNo:crypto.randomUUID(), productId:props.productId, revision:props.frame.revision,
    warehouseId:sourceId.value, targetWarehouseId:targetId.value, quantity:branch.result.quantity,
    branchId:branch.id, reason:answer.value })
  emit('plans')
}
</script>
<template>
  <div class="ch-split">
    <article class="ch-panel">
      <header class="ch-heading">
        <h3>未来七天 · 需求与到货</h3>
        <select aria-label="历史场景" class="ch-select" @change="restore(($event.target as HTMLSelectElement).value)" :disabled="busy">
          <option disabled selected>历史场景</option>
          <option v-for="s in saved" :key="s.id" :value="s.id">V{{ s.revision }} · {{ scenarioLabel(s.id) || s.id.slice(0,6) }} · {{ s.createdAt.slice(0,19).replace('T',' ') }}</option>
        </select>
      </header>
      <p class="ch-muted">基于 V{{ frame.revision }}，每天依次模拟到货、调拨和需求。调拨只在首日发生。</p>
      <fieldset :disabled="busy">
        <div class="ch-pair">
          <label>调出仓
            <select v-model="sourceId" class="ch-select"><option v-for="w in warehouses" :key="w.id" :value="w.id">{{ w.warehouseName }} · {{ frame.balances[w.id]||0 }} 件</option></select>
          </label>
          <label>调入仓
            <select v-model="targetId" class="ch-select" @change="origin=''"><option v-for="w in warehouses" :key="w.id" :value="w.id">{{ w.warehouseName }} · {{ frame.balances[w.id]||0 }} 件</option></select>
          </label>
        </div>
        <div class="ch-heading">
          <small>按日填写 · 单位为件</small>
          <el-button link type="primary" @click="importing=true">导入订单需求</el-button>
        </div>
        <p v-if="origin" class="ch-muted">{{ origin }}（来源仅保留在本标签页）</p>
        <table class="ch-table ch-inputs">
          <thead><tr><th>日期</th><th colspan="2">{{ source }}</th><th colspan="2">{{ target }}</th></tr>
            <tr><th></th><th>到货</th><th>需求</th><th>到货</th><th>需求</th></tr></thead>
          <tbody><tr v-for="(day,index) in days" :key="index">
            <th>D{{ index+1 }}</th>
            <td v-for="(key,k) in fields" :key="key">
              <input type="number" min="0" v-model.number="day[key]" :aria-label="`第${index+1}天${k<2?source:target}${k%2?'需求':'到货'}`"/>
            </td>
          </tr></tbody>
        </table>
        <label>候选调拨量（用逗号分隔）<input class="ch-select" v-model="choices" data-testid="quantities" /></label>
      </fieldset>
      <div class="ch-row">
        <span class="ch-risk">模拟 · 不会改动库存</span>
        <div class="ch-action">
          <el-button :disabled="busy" @click="run(true)">压力测试</el-button>
          <el-button type="primary" :loading="busy" @click="run(false)">运行推演</el-button>
        </div>
      </div>
      <small>压力测试会另存正常、延迟和增长三个场景，保留原始输入。</small>
    </article>
    <article class="ch-panel" data-testid="comparison">
      <h3>方案对比</h3>
        <p v-if="historical" class="ch-risk">历史分支仅用于复盘。<el-button link type="primary" :disabled="busy" @click="emit('latest')">切回最新版本</el-button></p>
      <el-empty v-if="!matches || !comparison" :image-size="94" :description="comparison ? '条件已变更，请重新运行推演' : '填写左侧条件，比较七天后的库存与缺货量'" />
      <template v-else-if="stress.length">
        <p>七天缺货件数 · 下方标注首次缺货日。每列从同一版本独立推演。</p>
        <table class="ch-table">
          <thead><tr><th>调拨</th><th>正常</th><th>延迟两天</th><th>增长 20%</th><th>最差</th></tr></thead>
          <tbody><tr v-for="r in stressRows" :key="r.quantity" data-testid="stress-row">
            <th>{{ r.quantity || '不调拨' }}</th>
            <td v-for="(result,i) in r.results" :key="i">
              <b :class="result.shortage?'ch-risk':'ch-green'">{{ result.shortage }}</b>
              <div v-if="result.shortage">D{{ result.points.find(p=>p.shortage)?.day }}</div>
            </td>
            <td>{{ r.worst }}</td>
          </tr></tbody>
        </table>
        <p>{{ target }}到货顺延两天，D6、D7 共 {{ days[5].targetIn+days[6].targetIn }} 件移至周外。增长情景仅将{{ target }}需求逐日增加 20%，向上取整。</p>
        <p class="ch-muted">仅供比较。请在最新库存上运行普通推演，再建草稿送审。</p>
      </template>
      <template v-else>
        <p v-if="!fresh && !historical" class="ch-muted">已恢复历史输入，重新运行推演后可建草稿。</p>
        <p class="ch-muted">按缺货量升序排列，缺货相同优先少调拨。折线表示每天未满足的需求。</p>
        <StockChart label="各方案每日缺货量" :axis="days.map((_,i)=>`D${i+1}`)"
          :lines="comparison.branches.map(({result:r})=>({ name:r.quantity?`调 ${r.quantity}`:'不调拨',data:r.points.map(p=>p.shortage) }))"/>
        <table class="ch-table">
          <thead><tr><th>调拨</th><th>{{ source }}期末</th><th>{{ target }}期末</th><th>缺货</th><th></th></tr></thead>
          <tbody>
            <tr v-for="(b,i) in comparison.branches" :key="b.id" :class="{'ch-best':i===0 && !busy}" data-testid="branch">
              <td>{{ b.result.quantity }} <small v-if="i===0 && !busy">推荐</small></td>
              <td>{{ b.result.points[6].source }}</td><td>{{ b.result.points[6].target }}</td><td>{{ b.result.shortage }}</td>
              <td><el-button :disabled="busy" link type="primary" @click="inspect(comparison,b)">复盘</el-button>
                <el-button v-if="can('erp:inventory:transfer') && b.result.quantity && !historical && fresh"
                :disabled="busy" link type="primary" @click="draft(b)">建草稿</el-button></td>
            </tr>
          </tbody>
        </table>
      </template>
    </article>
    <el-drawer v-model="importing" title="订单需求与回测" size="min(600px,100%)" destroy-on-close>
      <DemandPanel :product="product" :target="warehouses.find(w=>w.id===targetId)" :days="days" :historical="historical" @apply="applyDemand"/>
    </el-drawer>
    <el-drawer v-model="reviewing" title="预测与实绩" size="min(620px,100%)" destroy-on-close>
      <StockReview v-if="review" v-bind="review"/>
    </el-drawer>
  </div>
</template>
