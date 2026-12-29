<template>
  <main class="meeting-hub">
    <header><h2>视频会议</h2><p>创建会议，或用会议号加入正在进行的讨论。</p></header>
    <el-card shadow="never">
      <el-tabs v-model="tab">
        <el-tab-pane v-if="can('conference:room:create')" label="创建会议" name="create">
          <el-form label-position="top" @submit.prevent="create">
            <el-form-item label="会议名称" required>
              <el-input v-model.trim="form.name" maxlength="255" placeholder="输入会议名称" data-testid="room-name" />
            </el-form-item>
            <el-form-item label="议程"><el-input v-model.trim="form.description" type="textarea" maxlength="1000" /></el-form-item>
            <el-form-item label="人数上限"><el-input-number v-model="form.maxParticipants" :min="1" :max="1000" /></el-form-item>
            <el-form-item><el-checkbox v-model="form.isPrivate">使用入会密码</el-checkbox></el-form-item>
            <el-form-item v-if="form.isPrivate" label="入会密码" required>
              <el-input v-model="form.password" type="password" show-password maxlength="64" autocomplete="new-password" />
            </el-form-item>
            <el-button :loading="busy" native-type="submit" data-testid="room-create" type="primary">创建并进入</el-button>
          </el-form>
        </el-tab-pane>
        <el-tab-pane v-if="can('conference:room:join')" label="加入会议" name="join">
          <el-form label-position="top" @submit.prevent="enter(code)">
            <el-form-item label="会议号"><el-input v-model.trim="code" placeholder="输入会议号" /></el-form-item>
            <el-button native-type="submit" type="primary" :disabled="!code">加入会议</el-button>
          </el-form>
        </el-tab-pane>
      </el-tabs>
    </el-card>
    <el-card shadow="never" v-if="can('conference:room:view')">
      <div class="recent"><h3>最近会议</h3><el-button text @click="load">刷新</el-button></div>
      <el-table :data="rooms" empty-text="暂无会议">
        <el-table-column prop="name" label="名称" min-width="180" />
        <el-table-column label="状态" width="110"><template #default="{row}">{{ labels[row.status] }}</template></el-table-column>
        <el-table-column label="在线人数" width="110"><template #default="{row}">{{ row.activeUsers }} / {{ row.maxParticipants }}</template></el-table-column>
        <el-table-column label="创建时间" min-width="160"><template #default="{row}">{{ row.createdAt?.replace('T', ' ').slice(0,16) }}</template></el-table-column>
        <el-table-column label="操作" width="110"><template #default="{row}">
          <el-button v-if="can('conference:room:join')" :disabled="['CLOSED','ENDED'].includes(row.status)" link type="primary" @click="enter(row.roomId)">进入会议</el-button>
        </template></el-table-column>
      </el-table>
    </el-card>
  </main>
</template>

<script setup>
import { ref, reactive, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { can } from '@/utils/permission'
import { createRoom, listRooms } from '@/api/conference'
const router = useRouter()
const rooms = ref([]), busy = ref(false), code = ref('')
const tab = ref(can('conference:room:create') ? 'create' : 'join')
const form = reactive({ name: '', description: '', isPrivate: false, password: '', maxParticipants: 10 })
const labels = { WAITING: '等待中', ACTIVE: '进行中', PAUSED: '已暂停', CLOSED: '已关闭', ENDED: '已结束' }
async function load() {
  if (can('conference:room:view')) rooms.value = (await listRooms()).data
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
  } finally { busy.value = false }
}
watch(() => can('conference:room:create'), allowed => { tab.value = allowed ? 'create' : 'join' })
watch(() => can('conference:room:view'), load, { immediate: true })
</script>

<style scoped>
.meeting-hub { max-width: 1060px; margin: auto; padding: 20px; display: grid; grid-template-columns: minmax(0, 1fr); gap: 20px; }
.meeting-hub h2, .meeting-hub h3 { margin: 0; }
.meeting-hub p { color: var(--el-text-color-secondary); margin-bottom: 0; }
.meeting-hub form { max-width: 610px; }
.recent { display:flex; align-items:center; justify-content:space-between; margin-bottom:14px; }
</style>
