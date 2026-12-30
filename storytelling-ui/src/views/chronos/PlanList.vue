<template>
  <article class="ch-panel" data-testid="transfer-plans">
    <header class="ch-heading">
      <div><h3>我的调拨申请</h3><small>审批通过后，确认执行才会变更库存。库存版本变化需要重新提审。</small></div>
      <el-button @click="load" :loading="busy">刷新状态</el-button>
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
        <strong :class="['REJECTED','STALE'].includes(state) ? 'ch-risk' : 'ch-green'">{{ labels[state] }}</strong>
        <el-button v-if="state==='APPROVED'" :disabled="busy" type="primary" @click="run(plan,true)">确认执行</el-button>
        <el-button v-if="['DRAFT','SUBMITTED'].includes(state)" :disabled="busy" @click="run(plan,false)">{{ state==='DRAFT'?'提交审批':'重试提审' }}</el-button>
        <el-button v-if="['STALE','REJECTED'].includes(state)" @click="$emit('retry',plan)">重新推演</el-button>
      </div>
    </section>
  </article>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { type Plan, type Approval, planUrl, reviewUrl, get, post, labels } from '@/api/chronos'
const emit = defineEmits<{ refresh:[]; retry:[plan:Plan] }>()
const rows = ref<{ plan:Plan; state:string; comment?:string }[]>([])
const error = ref('')
const busy = ref(false)
async function load() {
  busy.value = true
  try {
    const [plans,reviews] = await Promise.all([get<Plan[]>(planUrl), get<Approval[]>(`${reviewUrl}/mine`)])
    rows.value = plans.map(plan=>{
      const review = reviews.find(entry=>entry.id===plan.id)
      return { plan, state:plan.state==='SUBMITTED' && review ? review.state : plan.state, comment:review?.comment }
    })
    error.value = ''
    emit('refresh')
  } catch { error.value = '暂时无法同步审核状态，请稍后刷新'; rows.value = [] }
  finally { busy.value = false }
}
async function run(plan:Plan, execute:boolean) {
  if (execute && !await ElMessageBox.confirm(`${plan.productName}：${plan.source} → ${plan.target}，${plan.request.quantity} 件`,
    '确认变更真实库存', { confirmButtonText:'执行调拨' }).catch(()=>false)) return
  busy.value = true
  try {
    const result = await post<Plan | Approval>(`${planUrl}/${plan.id}/${execute?'execute':'submit'}`)
    if (result.state==='STALE') ElMessage.warning('库存已变化，请重新推演')
    else ElMessage.success(execute?'调拨已执行':'已提交审批')
  } finally { await load() }
}
onMounted(load)
</script>
