<template>
  <section class="approval-desk" v-loading="busy">
    <header>
      <h2>两级审批</h2>
      <div class="actions">
        <el-button @click="refresh()">刷新</el-button>
        <el-button v-if="desk.admin" @click="deploy">部署流程</el-button>
        <el-button type="primary" :disabled="!desk.deployed" @click="edit(false)">发起申请</el-button>
      </div>
    </header>
    <el-alert v-if="failure" type="error" :closable="false" :title="failure" />
    <el-alert v-else-if="!desk.deployed && !busy" type="info" :closable="false"
      title="请先由管理员部署两级审批流程。" />
    <div class="desk-layout">
      <aside>
        <el-radio-group v-model="mine" size="small">
          <el-radio-button :value="false">最近申请</el-radio-button>
          <el-radio-button :value="true">待我处理（{{ pending.length }}）</el-radio-button>
        </el-radio-group>
        <el-empty v-if="!rows.length" description="暂无申请" :image-size="76" />
        <button v-for="row in rows" :key="row.instanceId" class="entry"
          :class="{ current: row.instanceId === current?.instanceId }"
          @click="show(row.instanceId)">
          <strong>{{ row.form.title }}</strong>
          <small>{{ status(row) }} · {{ time(row.createdAt) }}</small>
        </button>
      </aside>
      <article v-if="current" data-testid="workflow-detail">
        <header>
          <h3>{{ current.form.title }}</h3>
          <el-tag :type="tagType">{{ status(current) }}</el-tag>
        </header>
        <p class="meta">申请人 {{ current.applicantId }} · {{ time(current.createdAt) }}
          <span v-if="current.assignee"> · 当前处理人 {{ current.assignee }}</span>
        </p>
        <p class="reason">{{ current.form.reason }}</p>
        <div v-if="canAct && current.status !== 'REJECTED'" class="decision">
          <el-input v-model="comment" type="textarea" aria-label="审批意见" maxlength="1000"
            placeholder="审批意见（驳回时必填）" :rows="2" />
          <div class="actions">
            <el-button type="primary" @click="decide(true)">{{ current.delegated ? '建议通过' : '通过' }}</el-button>
            <el-button type="danger" plain @click="decide(false)">{{ current.delegated ? '建议驳回' : '驳回' }}</el-button>
            <template v-if="!current.delegated">
              <el-button @click="assign('delegate')">委派</el-button>
              <el-button @click="assign('transfer')">转办</el-button>
            </template>
          </div>
        </div>
        <div class="actions">
          <el-button v-if="canAct && current.status === 'REJECTED'" type="primary" @click="edit(true)">修改申请</el-button>
          <el-button v-if="desk.admin && current.taskId" @click="pause">{{ current.suspended ? '恢复' : '挂起' }}</el-button>
          <el-button @click="showDiagram">查看流程图</el-button>
        </div>
        <h4>审批记录</h4>
        <el-timeline>
          <el-timeline-item v-for="(entry, index) in current.history" :key="index" :timestamp="time(entry.time)">
            {{ entry.actorId }} · {{ actionLabels[entry.action] }}
            <span v-if="entry.targetId"> → {{ entry.targetId }}</span>
            <p v-if="entry.comment" class="reason">{{ entry.comment }}</p>
          </el-timeline-item>
        </el-timeline>
        <el-collapse>
          <el-collapse-item :title="`表单历史（${current.revisions.length} 版）`">
            <div v-for="(revision, index) in current.revisions" :key="index">
              <strong>第 {{ index + 1 }} 版 · {{ revision.title }}</strong>
              <p class="reason">{{ revision.reason }}</p>
            </div>
          </el-collapse-item>
        </el-collapse>
      </article>
      <el-empty v-else description="选择申请查看审批详情" />
    </div>
    <el-dialog v-model="viewingDiagram" title="流程图" width="min(700px, 94vw)" @closed="closeDiagram">
      <img v-if="imageUrl" :src="imageUrl" alt="两级审批流程图" style="max-width: 100%" />
    </el-dialog>
    <el-dialog v-model="editing" :title="revising ? '修改申请' : '发起申请'" width="min(520px, 94vw)" destroy-on-close>
      <el-form :model="form" label-position="top">
        <el-form-item label="申请标题" required><el-input v-model="form.title" maxlength="120" /></el-form-item>
        <el-form-item label="申请事由" required><el-input v-model="form.reason" type="textarea" :rows="4" maxlength="2000" /></el-form-item>
        <template v-if="!revising">
          <el-form-item label="一级审批人 ID"><el-input v-model.trim="form.firstApproverId" placeholder="留空由本人审批" /></el-form-item>
          <el-form-item label="二级审批人 ID"><el-input v-model.trim="form.secondApproverId" placeholder="留空由本人审批" /></el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="editing = false">取消</el-button>
        <el-button type="primary" :loading="busy" @click="submit">{{ revising ? '重新提交' : '提交申请' }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, ref, onMounted, onUnmounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { approval } from '@/api/workflowApproval'

const desk = ref({ items: [] })
const current = ref(null)
const busy = ref(false)
const failure = ref('')
const mine = ref(false)
const comment = ref('')
const editing = ref(false)
const revising = ref(false)
const form = ref({})
const viewingDiagram = ref(false)
const imageUrl = ref('')
const pending = computed(() => desk.value.items.filter(row => !row.suspended && row.assignee === desk.value.userId))
const rows = computed(() => mine.value ? pending.value : desk.value.items)
const canAct = computed(() => current.value && !current.value.suspended && current.value.assignee === desk.value.userId)
const tagType = computed(() => current.value?.status === 'APPROVED' ? 'success' : current.value?.status === 'REJECTED' ? 'danger' : 'warning')
const names = { REVIEW: '一级审批', CONFIRM: '二级审批', REJECTED: '待修改', APPROVED: '已通过', TERMINATED: '已终止' }
const actionLabels = {
  START: '发起申请', APPROVE: '通过', REJECT: '驳回', RESUBMIT: '重新提交', TRANSFER: '转办',
  DELEGATE: '委派', SUSPEND: '挂起', RESUME: '恢复', RECOMMEND_APPROVE: '建议通过', RECOMMEND_REJECT: '建议驳回'
}
const status = row => row.suspended ? '已挂起' : names[row.status]
const time = value => new Date(value).toLocaleString('zh-CN', { hour12: false })

async function perform(operation) {
  if (busy.value) return
  busy.value = true
  failure.value = ''
  try {
    await operation()
  } catch (error) {
    failure.value = error.response?.data?.message || '审批服务暂时不可用，请刷新后重试。'
  } finally {
    busy.value = false
  }
}

async function load() {
  desk.value = await approval.list()
  const id = current.value?.instanceId || rows.value[0]?.instanceId
  current.value = id ? await approval.detail(id) : null
  comment.value = ''
}
const refresh = () => perform(load)
const show = id => perform(async () => {
  current.value = await approval.detail(id)
  comment.value = ''
})
const deploy = () => perform(async () => {
  await approval.deploy()
  await load()
  ElMessage.success('两级审批流程已部署')
})
const update = operation => perform(async () => {
  current.value = await operation()
  comment.value = ''
  editing.value = false
  desk.value = await approval.list()
})

function edit(revise) {
  revising.value = revise
  form.value = revise ? { title: current.value.form.title, reason: current.value.form.reason } : { title: '', reason: '' }
  editing.value = true
}
function submit() {
  const { title, reason, firstApproverId, secondApproverId } = form.value
  if (!title.trim() || !reason.trim()) return ElMessage.warning('请填写申请标题和事由')
  if ([firstApproverId, secondApproverId].some(id => id && !/^[1-9]\d{0,18}$/.test(id))) {
    return ElMessage.warning('审批人 ID 应为正整数')
  }
  update(() => revising.value
    ? approval.resubmit(current.value.taskId, { title, reason })
    : approval.start({ title, reason, firstApproverId: firstApproverId || null, secondApproverId: secondApproverId || null }))
}
function decide(approved) {
  if (!approved && !comment.value.trim()) return ElMessage.warning('请填写驳回原因')
  update(() => approval.decide(current.value.taskId, approved, comment.value))
}
async function assign(action) {
  const result = await ElMessageBox.prompt('请输入接收人的用户 ID', action === 'transfer' ? '转办任务' : '委派任务', {
    inputPattern: /^[1-9]\d{0,18}$/, inputErrorMessage: '请输入有效的用户 ID'
  }).catch(() => null)
  if (result) update(() => approval.assign(current.value.taskId, action, result.value, comment.value))
}
const pause = () => update(() => approval.pause(current.value.instanceId, current.value.suspended))
const showDiagram = () => perform(async () => {
  imageUrl.value = URL.createObjectURL(await approval.diagram(current.value.instanceId))
  viewingDiagram.value = true
})
function closeDiagram() {
  if (imageUrl.value) URL.revokeObjectURL(imageUrl.value)
  imageUrl.value = ''
}
onUnmounted(closeDiagram)
onMounted(refresh)
</script>

<style scoped>
.approval-desk { padding: 20px; color: var(--el-text-color-primary); }
header, .actions { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; }
header { justify-content: space-between; }
h2, h3 { margin: 0; overflow-wrap: anywhere; }
.actions :deep(.el-button) { margin-left: 0; }
.desk-layout { display: grid; grid-template-columns: minmax(240px, 30%) 1fr; gap: 18px; margin-top: 18px; }
aside, article { background: var(--el-bg-color); border: 1px solid var(--el-border-color-light); border-radius: 8px; padding: 18px; min-width: 0; }
aside { max-height: 75vh; overflow-y: auto; }
.entry { display: block; width: 100%; text-align: left; padding: 14px 10px; border: 0; border-bottom: 1px solid var(--el-border-color-light); background: transparent; color: inherit; cursor: pointer; overflow-wrap: anywhere; }
.entry:hover, .entry.current { background: var(--el-color-primary-light-9); }
.entry.current strong { color: var(--el-color-primary); }
small, .meta { display: block; color: var(--el-text-color-secondary); margin-top: 6px; }
.reason { white-space: pre-wrap; overflow-wrap: anywhere; }
.decision, .decision .actions, .el-alert { margin: 14px 0; }
.el-timeline { padding-left: 5px; }
@media (max-width: 800px) {
  .desk-layout { grid-template-columns: 1fr; }
  aside { max-height: 250px; }
  .approval-desk { padding: 8px; }
}
</style>
