<template>
  <article class="ch-panel" data-testid="transfer-plans">
    <header class="ch-heading">
      <div><h3>我的调拨申请 · {{total}}</h3><small>审批通过后，确认执行才会变更库存。库存版本变化需要重新提审。</small></div>
      <div class="ch-action">
        <select aria-label="调拨状态" class="ch-select" v-model="filter" @change="load(1)">
          <option value="ALL">全部状态</option>
          <option v-for="(label,key) in labels" :key="key" :value="key">{{label}}</option>
        </select>
        <el-input placeholder="搜索商品或业务编号" v-model="keyword" maxlength="100" clearable style="width:min(220px,100%)" @keyup.enter="load(1)" @clear="load(1)"/>
        <el-button @click="load(1)" :loading="busy">刷新状态</el-button>
      </div>
    </header>
    <p v-if="error" class="ch-risk">{{ error }}</p>
    <el-empty v-else-if="!rows.length" description="暂无调拨申请" :image-size="75" />
    <section v-for="{plan,state,comment} in rows" :key="plan.id" class="ch-row" data-testid="my-transfer">
      <div>
        <b>{{ plan.productName }} · {{ plan.source }} → {{ plan.target }} · {{ plan.request.quantity }} 件</b>
        <p>{{ plan.request.reason }} <span v-if="comment"> / 审核意见：{{ comment }}</span></p>
        <small>{{ plan.createdAt.slice(0,16).replace('T',' ') }} · V{{ plan.request.revision }} · {{ plan.request.businessNo }}</small>
      </div>
      <div class="ch-action">
        <strong class="status-chip" :class="['REJECTED','STALE'].includes(state) ? 'ch-risk' : 'ch-green'">{{ labels[state] }}</strong>
        <el-button v-if="state==='EXECUTED' && plan.request.branchId" :disabled="busy" @click="inspect(plan)">复盘</el-button>
        <el-button v-if="state==='APPROVED'" :disabled="busy" type="primary" @click="run(plan,true)">确认执行</el-button>
        <el-button v-if="['DRAFT','SUBMITTED'].includes(state)" :disabled="busy" @click="run(plan,false)">{{ state==='DRAFT'?'提交审批':'重试提审' }}</el-button>
        <el-button v-if="['STALE','REJECTED'].includes(state)" @click="$emit('retry',plan)">重新推演</el-button>
      </div>
    </section>
    <el-pagination :current-page="current" :total="total" :page-size="20" :pager-count="5" layout="total,prev,pager,next" hide-on-single-page @current-change="load"/>
    <DecisionReview ref="review"/>
  </article>
</template>

<script setup lang="ts">
import { ref, onActivated, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { type Plan, type Approval, type Page, planUrl, get, post, labels } from '@/api/chronos'
import DecisionReview from './DecisionReview.vue'
const route=useRoute()
const filter=ref(String(route.query.state||'ALL'))
const keyword=ref(String(route.query.keyword||''))
const current=ref(1)
const total=ref(0)
const review=ref<InstanceType<typeof DecisionReview>>()
const emit = defineEmits<{ refresh:[]; retry:[plan:Plan] }>()
const rows = ref<{ plan:Plan; state:string; comment?:string }[]>([])
const error = ref('')
const busy = ref(false)
async function load(page=current.value) {
  busy.value = true
  try {
    const result=await get<Page<typeof rows.value[number]>>('/erp/workbench/transfers',{state:filter.value,current:page,size:20,keyword:keyword.value})
    rows.value=result.records
    total.value=result.total
    current.value=page
    error.value = ''
    emit('refresh')
  } catch { error.value = '暂时无法同步审核状态，请稍后刷新'; rows.value = [] }
  finally { busy.value = false }
}
async function inspect(plan:Plan){
  const selected=await get<Plan>(`${planUrl}/${plan.id}`)
  if(!selected.evidence)return ElMessage.info('旧申请可从历史场景中进入复盘')
  review.value?.open(selected.evidence.scenarioId,plan.request.branchId!)
}
async function run(plan:Plan, execute:boolean) {
  if (execute && !await ElMessageBox.confirm(`${plan.productName}：${plan.source} → ${plan.target}，${plan.request.quantity} 件`,
    '确认变更真实库存', { confirmButtonText:'执行调拨' }).catch(()=>false)) return
  busy.value = true
  try {
    const result = await post<Plan | Approval>(`${planUrl}/${plan.id}/${execute?'execute':'submit'}`)
    if (result.state==='STALE') ElMessage.warning('库存已变化，请重新推演')
    else ElMessage.success(execute?'调拨已执行':'已提交审批')
  } catch { ElMessage.warning('请核对最新状态后重试同一申请') }
  finally { await load() }
}
onMounted(()=>load())
onActivated(()=>{if(!busy.value)load()})
</script>
