<template>
  <section class="chronos inbox">
    <header class="page-header">
      <h2>调拨审核</h2>
      <div class="ch-action">
        <el-input clearable v-model="keyword" maxlength="100" placeholder="搜索商品或业务编号" style="width:min(240px,100%)" @keyup.enter="load(1)" @clear="load(1)"/>
        <el-button @click="load(1)" :loading="busy">刷新任务</el-button>
      </div>
    </header>
    <nav class="ch-tabs">
      <button v-for="(label,key) in scopes" :key="key" :aria-pressed="scope===key" @click="scope=key;load(1)">
        {{label}}{{scope===key?` · ${total}`:''}}
      </button>
    </nav>
    <article class="ch-panel">
      <p class="ch-muted" v-if="scope==='pending'">通过后由申请人确认执行，审批不会直接改变库存。</p>
      <p v-if="failure" class="ch-risk" role="alert">{{failure}}</p>
      <el-empty v-else-if="!busy&&!entries.length" :description="scope==='pending'?'暂无待审调拨':'暂无审核记录'" :image-size="80" />
      <article v-for="item in entries" :key="item.id" class="review-item" :data-testid="item.state==='PENDING'?'pending-transfer':'reviewed-transfer'">
        <div>
          <h3>{{item.plan.productName}}</h3>
          <p>{{ item.plan.source }} → {{ item.plan.target }} · <b>{{ item.plan.request.quantity }} 件</b></p>
          <small>申请人 #{{item.applicant}} · {{item.plan.createdAt.slice(0,16).replace('T',' ')}} · V{{item.plan.request.revision}}</small>
          <small class="business">{{item.plan.request.businessNo}}</small>
        </div>
        <div>
          <b>{{ item.plan.request.reason }}</b>
          <template v-if="item.plan.evidence">
            <p class="ch-muted">{{item.plan.evidence.name}} · {{item.plan.evidence.source}}</p>
            <p>七天缺货 <span>{{item.plan.evidence.noTransfer}} → {{item.plan.evidence.selected}} 件</span>
              <template v-if="item.plan.evidence.fee!=null"> · 费用 ¥{{item.plan.evidence.fee.toFixed(2)}}</template></p>
            <small v-if="item.plan.evidence.delayed!=null">到货延迟时缺 {{item.plan.evidence.delayed}} 件 · 需求增长时缺 {{item.plan.evidence.growth}} 件</small>
          </template>
          <p v-if="item.comment">审核意见：{{item.comment}}</p>
        </div>
        <div class="ch-action" v-if="item.state==='PENDING'">
          <el-button @click="decide(item,false)" :disabled="busy">驳回</el-button>
          <el-button type="primary" @click="decide(item,true)" :disabled="busy">通过调拨</el-button>
        </div>
        <strong v-else :class="['status-chip',item.state==='APPROVED'?'ch-green':'ch-risk']">{{item.state==='APPROVED'?'已通过':'已驳回'}}</strong>
      </article>
      <el-pagination hide-on-single-page :current-page="current" :total="total" :page-size="20" :pager-count="5" layout="total,prev,pager,next" @current-change="load"/>
    </article>
  </section>
</template>
<script setup lang="ts">
import { ref, onActivated, onDeactivated } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessageBox, ElMessage } from 'element-plus'
import { get, post, reviewUrl, type Approval, type Page } from '@/api/chronos'
import '../chronos/workspace.css'
const entries = ref<Approval[]>([])
const busy = ref(false)
const route=useRoute()
const scopes={pending:'待我复核',reviewed:'我的审核记录'}
const scope=ref<keyof typeof scopes>('pending')
const keyword=ref('')
const total=ref(0)
const current=ref(1)
const failure=ref('')
let sequence=0
async function load(page=current.value) {
  const seq=++sequence
  busy.value = true
  try {
    const result=await get<Page<Approval>>(`${reviewUrl}/queue`,{scope:scope.value,keyword:keyword.value,current:page,size:20})
    if(seq!==sequence)return
    entries.value=result.records
    total.value=result.total
    current.value=page
    failure.value=''
  } catch {
    if(seq===sequence){entries.value=[];failure.value='未能获取审核任务，请刷新重试'}
  } finally { if(seq===sequence)busy.value=false }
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
  } catch { ElMessage.warning('审核结果暂时无法确认，正在重新读取任务') }
  finally { await load() }
}
function refreshOnFocus() {
  if (!busy.value) load()
}
onActivated(() => {
  window.addEventListener('focus', refreshOnFocus)
  keyword.value=String(route.query.keyword||'')
  scope.value='pending'
  load(1)
})
onDeactivated(() => window.removeEventListener('focus', refreshOnFocus))
</script>
<style scoped>
.review-item { display:grid;grid-template-columns:minmax(0,1fr) minmax(0,1.2fr) auto;gap:24px;padding:24px 0;border-top:1px solid var(--line);align-items:center }
.review-item>div{min-width:0}
.review-item p{margin:6px 0}
.review-item p span{color:var(--brand);font-weight:600}
.business{display:block;user-select:text}
@media(max-width:860px){.review-item{grid-template-columns:1fr;gap:12px}}
</style>
