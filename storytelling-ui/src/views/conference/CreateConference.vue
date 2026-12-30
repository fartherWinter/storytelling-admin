<template>
  <main class="meeting-hub" :class="{'read-only':!can('conference:room:create')&&!can('conference:room:join')}">
    <header><h2>视频会议</h2><el-button v-if="can('conference:room:view')" :loading="loading" @click="load"><el-icon><Refresh/></el-icon>刷新</el-button></header>
    <section v-if="can('conference:room:create') || can('conference:room:join')" class="meeting-form">
      <el-tabs v-model="tab">
        <el-tab-pane v-if="can('conference:room:create')" label="创建会议" name="create">
          <el-form label-position="top" @submit.prevent="create">
            <el-form-item label="会议名称" required>
              <el-input v-model.trim="form.name" maxlength="255" placeholder="输入会议名称" data-testid="room-name" />
            </el-form-item>
            <el-form-item label="议程"><el-input v-model.trim="form.description" type="textarea" :rows="3" placeholder="填写本次会议的讨论事项" maxlength="1000" /></el-form-item>
            <el-form-item label="人数上限"><el-input-number v-model="form.maxParticipants" :min="1" :max="1000" /></el-form-item>
            <el-form-item><el-checkbox v-model="form.isPrivate">使用入会密码</el-checkbox></el-form-item>
            <el-form-item v-if="form.isPrivate" label="入会密码" required>
              <el-input v-model="form.password" type="password" show-password maxlength="64" autocomplete="new-password" />
            </el-form-item>
            <el-button :loading="busy" native-type="submit" data-testid="room-create" type="primary"><el-icon><VideoCamera/></el-icon>创建并进入</el-button>
          </el-form>
        </el-tab-pane>
        <el-tab-pane v-if="can('conference:room:join')" label="加入会议" name="join">
          <el-form label-position="top" @submit.prevent="enter(code)">
            <el-form-item label="会议号"><el-input v-model.trim="code" placeholder="输入会议号" /></el-form-item>
            <el-button native-type="submit" type="primary" :disabled="!code">加入会议</el-button>
          </el-form>
        </el-tab-pane>
      </el-tabs>
    </section>
    <section class="history" v-if="can('conference:room:view')">
      <div class="recent"><h3>最近会议</h3><el-checkbox v-model="availableOnly">仅看可加入</el-checkbox></div>
      <el-table :data="filtered" v-loading="loading" :empty-text="failed?'未能加载会议，请刷新重试':availableOnly?'没有可加入的会议':'暂无会议'">
        <el-table-column label="会议 / 创建时间" min-width="160"><template #default="{row}">
          <b>{{ row.name }}</b><small>{{ row.createdAt?.replace('T',' ').slice(0,16) }}</small>
          <small class="summary">{{ labels[row.status] }} · 在线 {{ row.activeUsers }} / {{ row.maxParticipants }}</small>
        </template></el-table-column>
        <el-table-column v-if="!compact" label="状态" width="112"><template #default="{row}">
          <span class="status-chip" :class="{'is-active':row.status==='ACTIVE'}">{{ labels[row.status] }}</span>
        </template></el-table-column>
        <el-table-column v-if="!compact" label="在线人数" width="112"><template #default="{row}">{{ row.activeUsers }} / {{ row.maxParticipants }}</template></el-table-column>
        <el-table-column v-if="can('conference:room:join')" label="操作" width="94" align="right"><template #default="{row}">
          <el-button v-if="can('conference:room:join')" :disabled="['CLOSED','ENDED'].includes(row.status)" link type="primary" @click="enter(row.roomId)">进入会议</el-button>
        </template></el-table-column>
      </el-table>
    </section>
  </main>
</template>

<script setup>
import { computed, onActivated, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { can } from '@/utils/permission'
import { createRoom, listRooms } from '@/api/conference'
const router = useRouter()
const rooms = ref([]), busy = ref(false), code = ref('')
const media = window.matchMedia('(max-width: 780px)')
const compact = ref(media.matches)
const resize = () => { compact.value = media.matches }
media.addEventListener('change', resize)
onBeforeUnmount(() => media.removeEventListener('change', resize))
const loading = ref(false), failed = ref(false), availableOnly = ref(false)
const filtered = computed(() => availableOnly.value ? rooms.value.filter(r => !['CLOSED','ENDED'].includes(r.status)) : rooms.value)
const tab = ref(can('conference:room:create') ? 'create' : 'join')
const form = reactive({ name: '', description: '', isPrivate: false, password: '', maxParticipants: 10 })
const labels = { WAITING: '等待中', ACTIVE: '进行中', PAUSED: '已暂停', CLOSED: '已关闭', ENDED: '已结束' }
async function load() {
  if (loading.value || !can('conference:room:view')) return
  loading.value = true
  try {
    rooms.value = (await listRooms()).data
    failed.value = false
  } catch {
    rooms.value = []
    failed.value = true
  } finally { loading.value = false }
}
function enter(roomId) {
  if (roomId) return router.push(`/conference/${encodeURIComponent(roomId)}`)
}
async function create() {
  if (!form.name || (form.isPrivate && !form.password.trim())) return ElMessage.warning('请填写会议名称和入会密码')
  busy.value = true
  try {
    const { data } = await createRoom({ ...form, password: form.isPrivate ? form.password : undefined })
    await enter(data.roomId)
    form.password = ''
    form.name = ''
    form.description = ''
    form.isPrivate = false
  } catch { /* The request handler displays the creation error. */ }
  finally { busy.value = false }
}
watch(() => can('conference:room:create'), allowed => { tab.value = allowed ? 'create' : 'join' })
watch(() => can('conference:room:view'), load)
onActivated(load)
</script>

<style scoped>
.meeting-hub { display:grid;grid-template-columns:minmax(0,1fr);gap:24px }
.meeting-hub>header,.recent { display:flex;align-items:center;justify-content:space-between }
.meeting-hub .meeting-form,.history { min-width:0 }
.meeting-form :deep(.el-tabs__nav-wrap:after) { height:1px;background:var(--line) }
.meeting-form :deep(.el-tabs__header) { margin-bottom:22px }
.meeting-form form { max-width:520px;padding-bottom:14px }
.meeting-form form>.el-button { width:100% }
.meeting-hub .el-icon { margin-right:7px }
.recent { min-height:40px;margin-bottom:20px }
.history small { display:block;font-size:12px;color:var(--slate);margin-top:3px }
.history .summary { display:none }
.history .status-chip.is-active { color:var(--el-color-success) }
.read-only .history { grid-column:1/-1 }
@media(min-width:1240px) {
  .meeting-form { padding-right:26px;border-right:1px solid var(--line) }
}
@media(max-width:780px) {
  .meeting-hub { gap:16px }
  .history .summary { display:block }
}
</style>
