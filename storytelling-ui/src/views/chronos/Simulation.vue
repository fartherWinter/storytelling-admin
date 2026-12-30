<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { can } from '@/utils/permission'
import { get, post, planUrl, planningUrl, type Origin, type Detail, type Frame, type Warehouse, type Branch, type Comparison, type Plan, type Day, type Actual, type Product } from '@/api/chronos'
import WeekInputs from './WeekInputs.vue'
import { amounts, blankWeek, cost, fields, inputProblem } from './planning'
import StockChart from './StockChart.vue'
import StockReview from './StockReview.vue'
import { reconcile } from './reconcile'

const props = defineProps<{ productId:number; product?:Product; latest:number; frame:Frame; warehouses:Warehouse[]; retry?:Plan }>()
const emit = defineEmits<{ plans:[]; latest:[]; seek:[version:number] }>()
const sourceId = ref(props.retry?.request.warehouseId ?? props.warehouses[0]?.id)
const targetId = ref(props.retry?.request.targetWarehouseId ?? props.warehouses[1]?.id)
const days = ref<Day[]>(props.retry ? blankWeek() : Array.from({length:7},(_,i)=>({
  sourceDemand:i===4?45:0, targetDemand:i===2?30:0, sourceIn:0, targetIn:0
})))
const name = ref('七日补货')
const unitFee = ref<number>()
const schedule = ref<Day[]>()
const choices = ref(props.retry ? String(props.retry.request.quantity) : '20, 30, 40')
const comparison = ref<Comparison>()
const origin = ref<Origin>()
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
const saved = ref<{id:string;revision:number;createdAt:string;name?:string;tag?:string}[]>([])
const busy = ref(false)
const sourceWarehouse = computed(()=>props.warehouses.find(x=>x.id===sourceId.value))
const targetWarehouse = computed(()=>props.warehouses.find(x=>x.id===targetId.value))
const source = computed(()=>sourceWarehouse.value?.warehouseName)
const target = computed(()=>targetWarehouse.value?.warehouseName)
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
function resetOrigin(){
  origin.value=undefined
  schedule.value=undefined
  fresh.value=false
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
const tags:Record<string,string>={NORMAL:'压力 · 正常',DELAY:'压力 · 延迟',GROWTH:'压力 · 增长'}
const scenarioLabel = (s:typeof saved.value[number])=>[tags[s.tag||''],s.name].filter(Boolean).join(' / ')||s.id.slice(0,6)
async function list() { saved.value = await get('/erp/simulations', { productId:props.productId }) }
onMounted(async()=>{
  const retry=props.retry
  if(retry?.request.branchId){
    busy.value=true
    try{
      const plan=await get<Plan>(`${planUrl}/${retry.id}`)
      if(plan.evidence)await restore(plan.evidence.scenarioId,true)
    }catch{ElMessage.warning('原方案暂时无法读取，请核对需求后再推演')}
    finally{busy.value=false}
  }
  await list()
})
async function restore(id:string,copy=false) {
  busy.value=true
  try {
    const result=await get<Detail>(`${planningUrl}/runs/${id}`)
    const data=result.baseline
    fresh.value=false
    stress.value=!copy&&result.run?.mode==='PRESSURE'?result.stress:[]
    origin.value=result.run?.origin
    schedule.value=result.run?.schedule
    name.value=result.run?.name||'七日补货'
    unitFee.value=result.run?.unitFee??undefined
    sourceId.value=data.input.assumptions.sourceId
    targetId.value=data.input.assumptions.targetId
    days.value=data.input.assumptions.days.map(d=>({...d}))
    choices.value=data.branches.map(b=>b.result.quantity).filter(Boolean).sort((a,b)=>a-b).join(', ')
    if(!copy){
      emit('seek',data.input.revision)
      comparison.value=data
    }
  } catch { ElMessage.warning('该场景暂时无法恢复') }
  finally { busy.value=false }
}
async function run(pressure:boolean) {
  const quantities=amounts(choices.value)
  const warning=inputProblem(days.value,quantities,unitFee.value)
  if(warning)return ElMessage.warning(warning)
  if(!name.value.trim()||!quantities.length||sourceId.value===targetId.value) return ElMessage.warning('请填写方案名、调拨量并选择不同仓库')
  busy.value=true
  fresh.value=false
  stress.value=[]
  comparison.value=undefined
  try {
    const result=await post<Detail>(`${planningUrl}/runs`,{runKey:crypto.randomUUID(),name:name.value.trim(),
      mode:pressure?'PRESSURE':'SINGLE',input:current.value,amounts:quantities,unitFee:unitFee.value,
      origin:origin.value,schedule:schedule.value})
    comparison.value=result.baseline
    stress.value=result.stress
    fresh.value=!pressure
  } catch { ElMessage.warning('推演未完成，请核对库存与输入') }
  finally { busy.value=false; await list() }
}
async function draft(branch:Branch) {
  const answer = await ElMessageBox.prompt(`${source.value} → ${target.value} · ${branch.result.quantity} 件`,
    '创建真实调拨草稿', { inputValue:'七日需求补货', inputValidator:v=>!!v?.trim()&&v.length<=200||'请填写原因（最多 200 字）' }).catch(()=>null)
  if (!answer) return
  await post(planUrl,{ businessNo:`SIM-${branch.id}`, productId:props.productId, revision:props.frame.revision,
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
          <option v-for="s in saved" :key="s.id" :value="s.id">V{{ s.revision }} · {{ scenarioLabel(s) }} · {{ s.createdAt.slice(0,19).replace('T',' ') }}</option>
        </select>
      </header>
      <p class="ch-muted">基于 V{{ frame.revision }}，每天依次模拟到货、调拨和需求。调拨只在首日发生。</p>
      <fieldset :disabled="busy">
        <div class="ch-pair">
          <label>调出仓
            <select v-model="sourceId" class="ch-select" @change="resetOrigin"><option v-for="w in warehouses" :key="w.id" :value="w.id">{{ w.warehouseName }} · {{ frame.balances[w.id]||0 }} 件</option></select>
          </label>
          <label>调入仓
            <select v-model="targetId" class="ch-select" @change="resetOrigin"><option v-for="w in warehouses" :key="w.id" :value="w.id">{{ w.warehouseName }} · {{ frame.balances[w.id]||0 }} 件</option></select>
          </label>
        </div>
        <WeekInputs v-if="sourceWarehouse && targetWarehouse" :key="`${sourceId}-${targetId}`" :product="product" :source="sourceWarehouse"
          :target="targetWarehouse" :historical="historical" :days="days" v-model:origin="origin" v-model:schedule="schedule" @changed="fresh=false"/>
        <div class="ch-pair">
          <label>方案名称<input v-model="name" maxlength="80" class="ch-select" @input="fresh=false"/></label>
          <label>单位调拨费（元）<el-input-number v-model="unitFee" :controls="false" :min="0" :precision="2" placeholder="选填" @change="fresh=false"/></label>
        </div>
        <label>候选调拨量（用逗号分隔）<input class="ch-select" v-model="choices" data-testid="quantities" @input="fresh=false" /></label>
      </fieldset>
      <div class="ch-row">
        <span class="ch-risk">模拟 · 不会改动库存</span>
        <div class="ch-action" v-if="can('erp:planning:run')">
          <el-button :disabled="busy" @click="run(true)">压力测试</el-button>
          <el-button type="primary" :loading="busy" @click="run(false)">运行推演</el-button>
        </div>
        <span v-else class="ch-muted">当前账号仅可查看</span>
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
        <p v-if="!fresh && !historical" class="ch-muted">重新运行推演后可建草稿。</p>
        <p class="ch-muted">按缺货量升序排列，缺货相同优先少调拨。折线表示每天未满足的需求。</p>
        <StockChart label="各方案每日缺货量" :axis="days.map((_,i)=>`D${i+1}`)"
          :lines="comparison.branches.map(({result:r})=>({ name:r.quantity?`调 ${r.quantity}`:'不调拨',data:r.points.map(p=>p.shortage) }))"/>
        <table class="ch-table">
          <thead><tr><th>调拨</th><th>{{ source }}期末</th><th>{{ target }}期末</th><th>缺货</th><th v-if="unitFee!=null">费用</th><th></th></tr></thead>
          <tbody>
            <tr v-for="(b,i) in comparison.branches" :key="b.id" :class="{'ch-best':i===0 && !busy}" data-testid="branch">
              <td>{{ b.result.quantity }} <small v-if="i===0 && !busy">推荐</small></td>
              <td>{{ b.result.points[6].source }}</td><td>{{ b.result.points[6].target }}</td><td>{{ b.result.shortage }}</td><td v-if="unitFee!=null">{{ cost(b.result.quantity,unitFee) }}</td>
              <td><el-button :disabled="busy" link type="primary" @click="inspect(comparison,b)">复盘</el-button>
                <el-button v-if="can('erp:inventory:transfer') && b.result.quantity && !historical && fresh"
                :disabled="busy" link type="primary" @click="draft(b)">建草稿</el-button></td>
            </tr>
          </tbody>
        </table>
      </template>
    </article>
    <el-drawer v-model="reviewing" title="预测与实绩" size="min(620px,100%)" destroy-on-close>
      <StockReview v-if="review" v-bind="review"/>
    </el-drawer>
  </div>
</template>
