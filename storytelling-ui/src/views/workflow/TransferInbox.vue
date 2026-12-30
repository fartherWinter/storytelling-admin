<template>
  <section class="chronos inbox">
    <header class="ch-heading">
      <div><small>库存协同 / 审批中心</small><h2>调拨审核</h2></div>
      <el-button @click="load" :loading="busy">刷新任务</el-button>
    </header>
    <article class="ch-panel">
      <h3>待我复核 · {{ pending.length }}</h3>
      <p class="ch-muted">通过后由申请人确认执行，审批不会直接改变库存。</p>
      <el-empty v-if="!pending.length" description="暂无待审调拨" :image-size="80" />
      <div v-for="item in pending" :key="item.id" class="ch-row" data-testid="pending-transfer">
        <div>
          <b>{{ item.plan.productName }} · {{ item.plan.source }} → {{ item.plan.target }} · {{ item.plan.request.quantity }} 件</b>
          <p>{{ item.plan.request.reason }}</p>
          <small>申请人 #{{ item.applicant }} · V{{ item.plan.request.revision }} · {{ item.plan.request.businessNo }}</small>
        </div>
        <div><el-button @click="decide(item,false)" :disabled="busy">驳回</el-button>
        <el-button type="primary" @click="decide(item,true)" :disabled="busy">通过调拨</el-button></div>
      </div>
    </article>
    <article class="ch-panel">
      <h3>我的审核记录</h3>
      <div class="ch-row" v-for="item in entries.filter(x=>x.state!=='PENDING')" :key="item.id">
        <div>{{ item.plan.productName }} · {{ item.plan.request.businessNo }}<p>{{ item.comment }}</p></div>
        <b>{{ item.state==='APPROVED' ? '已通过' : '已驳回' }}</b>
      </div>
    </article>
  </section>
</template>
<script setup lang="ts">
import { computed, ref, onActivated, onDeactivated } from 'vue'
import { ElMessageBox, ElMessage } from 'element-plus'
import { get, post, reviewUrl, type Approval } from '@/api/chronos'
import '../chronos/workspace.css'
const entries = ref<Approval[]>([])
const busy = ref(false)
const pending = computed(() => entries.value.filter(x=>x.state==='PENDING'))
async function load() {
  busy.value = true
  try { entries.value = await get<Approval[]>(`${reviewUrl}/inbox`) }
  catch { entries.value = [] }
  finally { busy.value = false }
}
async function decide(item:Approval, approved:boolean) {
  const result = await ElMessageBox.prompt(`${item.plan.source} → ${item.plan.target} · ${item.plan.request.quantity} 件`,
    approved ? '确认通过调拨' : '驳回申请', { inputPlaceholder:approved?'审核意见（选填）':'请填写驳回原因',
      inputValidator:value=> (approved || !!value?.trim()) && (value?.length || 0)<=500 || '请核对意见（最多 500 字）',
      confirmButtonText:'确认审核' }).catch(()=>null)
  if (!result) return
  busy.value = true
  try {
    await post(`${reviewUrl}/${item.id}/decision`, { approved, comment:result.value })
    ElMessage.success('已记录审核结果')
  } finally { await load() }
}
function refreshOnFocus() {
  if (!busy.value) load()
}
onActivated(() => {
  window.addEventListener('focus', refreshOnFocus)
  load()
})
onDeactivated(() => window.removeEventListener('focus', refreshOnFocus))
</script>
