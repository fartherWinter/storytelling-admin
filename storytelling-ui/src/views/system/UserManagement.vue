<template>
  <main class="users directory">
    <header>
      <h2>用户管理</h2>
      <el-button v-if="can('system:user:add')" type="primary" @click="open()"><el-icon><Plus/></el-icon>新增用户</el-button>
    </header>
    <el-card shadow="never">
      <el-form class="filters" inline @submit.prevent="search">
        <el-form-item><el-input v-model.trim="filters.userName" placeholder="登录账号" aria-label="登录账号" clearable data-testid="user-search" /></el-form-item>
        <el-form-item><el-tree-select v-model="filters.deptId" :data="departments" placeholder="全部部门" aria-label="部门" check-strictly node-key="id" clearable /></el-form-item>
        <el-form-item><el-select v-model="filters.status" clearable placeholder="全部状态" aria-label="账号状态">
          <el-option label="启用" value="0" /><el-option label="禁用" value="1" />
        </el-select></el-form-item>
        <el-button native-type="submit">查询</el-button>
        <el-button text @click="reset">重置</el-button>
      </el-form>
      <el-table :data="rows" v-loading="loading" row-key="userId" empty-text="未找到用户">
        <el-table-column label="姓名 / 登录账号" min-width="145"><template #default="{row}">
          <span class="identity">{{ row.nickName || '—' }}</span>
          <span class="subline">{{ row.userName }}</span>
          <div class="compact-info" v-if="compact">
            <span v-if="row.deptName" class="subline">{{ row.deptName }}</span>
            <span v-if="row.phoneNumber" class="subline">{{ row.phoneNumber }}</span>
            <span v-if="row.email" class="subline">{{ row.email }}</span>
            <span class="status-chip" :class="{enabled:row.status===0}">{{ row.status===0?'启用':'禁用' }}</span>
          </div>
        </template></el-table-column>
        <template v-if="!compact">
          <el-table-column prop="deptName" label="部门" min-width="115" show-overflow-tooltip />
          <el-table-column label="联系方式" min-width="170"><template #default="{row}">
            {{ row.phoneNumber || '—' }}<span v-if="row.email" class="subline">{{ row.email }}</span>
          </template></el-table-column>
          <el-table-column label="状态" width="88"><template #default="{ row }">
            <span class="status-chip" :class="{enabled:row.status===0}">{{ row.status===0?'启用':'禁用' }}</span>
          </template></el-table-column>
        </template>
        <el-table-column label="操作" :align="compact?'right':'left'" :width="compact?130:232"><template #default="{ row }">
          <span v-if="Number(row.userId) === 1" class="muted">内置管理员</span>
          <template v-else>
            <el-button v-if="can('system:user:edit') && can('system:user:query')" link type="primary" @click="open(row)">编辑</el-button>
            <el-button v-if="can('system:user:edit')" link type="primary" @click="changeStatus(row)">{{ row.status === 0 ? '禁用' : '启用' }}</el-button>
            <el-button v-if="can('system:user:resetPwd')" link type="primary" @click="resetPassword(row)">重置密码</el-button>
            <el-popconfirm v-if="can('system:user:remove')" :title="`删除用户 ${row.userName}？`" confirm-button-text="确认删除" @confirm="remove(row)">
              <template #reference><el-button type="danger" link>删除</el-button></template>
            </el-popconfirm>
          </template>
        </template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="filters.current" :page-size="filters.size" :total="total" :pager-count="compact?5:7" layout="total, prev, pager, next" @current-change="load" />
    </el-card>
    <el-dialog v-model="visible" :title="form.userId ? '编辑用户' : '新增用户'" width="min(500px, 94vw)" destroy-on-close @closed="form = {}">
      <el-form label-width="90px" @submit.prevent="save">
        <el-form-item label="登录账号" required><el-input v-model.trim="form.userName" :disabled="!!form.userId" maxlength="30" autocomplete="off" /></el-form-item>
        <el-form-item label="姓名" required><el-input v-model.trim="form.nickName" maxlength="30" /></el-form-item>
        <el-form-item v-if="!form.userId" label="初始密码" required><el-input v-model="form.password" show-password type="password" autocomplete="new-password" placeholder="至少 8 位" /></el-form-item>
        <el-form-item label="部门" required><el-tree-select v-model="form.deptId" :data="departments" node-key="id" check-strictly data-testid="user-dept" /></el-form-item>
        <el-form-item label="角色"><el-select v-model="form.roleIds" multiple filterable data-testid="user-roles">
          <el-option v-for="role of roles" :key="role.roleId" :label="role.roleName" :value="role.roleId" :disabled="role.status !== '0'" />
        </el-select></el-form-item>
        <el-form-item label="岗位"><el-select v-model="form.postIds" multiple filterable data-testid="user-posts">
          <el-option v-for="post of posts" :key="post.postId" :label="post.postName" :value="post.postId" :disabled="Number(post.status) !== 0" />
        </el-select></el-form-item>
        <el-form-item label="手机号"><el-input v-model.trim="form.phoneNumber" maxlength="11" /></el-form-item>
        <el-form-item label="邮箱"><el-input v-model.trim="form.email" maxlength="50" type="email" /></el-form-item>
        <el-form-item><el-button type="primary" native-type="submit" :loading="saving">保存用户</el-button><el-button @click="visible = false">取消</el-button></el-form-item>
      </el-form>
    </el-dialog>
  </main>
</template>

<script setup>
import { reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { can } from '@/utils/permission'
import { useCompactDirectory } from './directory'
import { getUserPage, getUserInfo, addUser, updateUser, updateUserStatus, deleteUser, resetUserPassword, getDeptTree, getRoleList, getPostList } from '@/api/system'

const compact = useCompactDirectory()
const initial = () => ({ current: 1, size: 10, userName: '', status: undefined, deptId: undefined })
const filters = reactive(initial())
const rows = ref([]), total = ref(0), loading = ref(false)
const departments = ref([]), roles = ref([]), posts = ref([])
const visible = ref(false), form = ref({}), saving = ref(false)
const validPassword = raw => raw?.trim() && raw.length >= 8 && new TextEncoder().encode(raw).length <= 72
const passwordHint = '密码至少 8 位，最多 72 字节'

async function load() {
  loading.value = true
  try {
    const { data } = await getUserPage(filters)
    rows.value = data.records
    total.value = Number(data.total)
  } finally { loading.value = false }
}
function search() { filters.current = 1; return load() }
function reset() { Object.assign(filters, initial()); return load() }
watch(() => can('system:user:list'), async allowed => {
  if (!allowed) return
  const [tree] = await Promise.all([getDeptTree(), load()])
  departments.value = tree.data
}, { immediate: true })

async function open(row) {
  const [roleData, postData, user] = await Promise.all([getRoleList(), getPostList(), row && getUserInfo(row.userId)])
  roles.value = roleData.data.filter(role => Number(role.roleId) !== 1)
  posts.value = postData.data
  const { userId, userName, nickName, email, phoneNumber, deptId, roleIds = [], postIds = [] } = user?.data || {}
  form.value = { userId, userName, nickName, email, phoneNumber, deptId, roleIds, postIds }
  visible.value = true
}
async function save() {
  const data = form.value
  if (!data.userName || !data.nickName || !data.deptId) return ElMessage.warning('请填写登录账号、姓名并选择部门')
  if (!data.userId && !validPassword(data.password)) return ElMessage.warning(passwordHint)
  saving.value = true
  try {
    if (data.userId) await updateUser(data)
    else await addUser({ ...data, status: 0 })
    visible.value = false
    ElMessage.success('用户已保存')
    await load()
  } finally { saving.value = false }
}
async function changeStatus({ userId, status }) {
  await updateUserStatus(userId, status === 0 ? 1 : 0)
  await load()
}
async function resetPassword({ userName }) {
  const input = await ElMessageBox.prompt(`为 ${userName} 设置新密码，原登录会话将失效。`, '重置密码', {
    inputType: 'password', inputValidator: value => validPassword(value) || passwordHint,
    confirmButtonText: '确认重置', cancelButtonText: '取消'
  }).catch(() => null)
  if (!input) return
  await resetUserPassword(userName, input.value)
  ElMessage.success('密码已重置')
}
async function remove({ userId }) {
  await deleteUser(userId)
  if (rows.value.length === 1 && filters.current > 1) filters.current--
  await load()
}
</script>
