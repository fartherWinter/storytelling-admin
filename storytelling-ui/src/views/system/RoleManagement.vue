<template>
  <main class="roles directory">
    <header><h2>角色管理</h2>
      <el-button v-if="can('system:role:add')" type="primary" @click="open()"><el-icon><Plus/></el-icon>新增角色</el-button>
    </header>
    <el-card shadow="never">
      <el-form inline class="filters" @submit.prevent="search">
        <el-form-item><el-input v-model.trim="filters.roleName" placeholder="角色名称" aria-label="角色名称" clearable data-testid="role-search" /></el-form-item>
        <el-form-item><el-select v-model="filters.status" placeholder="全部状态" aria-label="角色状态" clearable>
          <el-option label="启用" value="0" /><el-option label="禁用" value="1" />
        </el-select></el-form-item>
        <el-button native-type="submit">查询</el-button>
        <el-button text @click="reset">重置</el-button>
      </el-form>
      <el-table v-loading="loading" :data="rows" row-key="roleId" empty-text="未找到角色">
        <el-table-column label="角色名称 / 标识" min-width="145"><template #default="{row}">
          <span class="identity">{{ row.roleName }}</span><span class="subline">{{ row.roleKey }}</span>
          <div class="compact-info" v-if="compact">
            <span class="subline">{{ scopes[row.dataScope] }} · 排序 {{ row.roleSort }}</span>
            <span class="status-chip" :class="{enabled:row.status==='0'}">{{ row.status==='0'?'启用':'禁用' }}</span>
          </div>
        </template></el-table-column>
        <template v-if="!compact">
          <el-table-column prop="roleSort" label="排序" width="85" />
          <el-table-column label="数据范围" min-width="140"><template #default="{ row }">{{ scopes[row.dataScope] }}</template></el-table-column>
          <el-table-column label="状态" width="95"><template #default="{ row }">
            <span class="status-chip" :class="{enabled:row.status==='0'}">{{ row.status==='0'?'启用':'禁用' }}</span>
          </template></el-table-column>
        </template>
        <el-table-column label="操作" :align="compact?'right':'left'" :width="compact?130:195"><template #default="{ row }">
          <span v-if="Number(row.roleId) === 1" class="muted">内置管理员</span>
          <template v-else>
            <el-button v-if="can('system:role:edit') && can('system:role:query')" link type="primary" @click="open(row)">编辑</el-button>
            <el-button v-if="can('system:role:edit')" link type="primary" @click="toggle(row)">{{ row.status === '0' ? '禁用' : '启用' }}</el-button>
            <el-popconfirm v-if="can('system:role:remove')" :title="`删除角色 ${row.roleName}？`" confirm-button-text="确认删除" @confirm="remove(row)">
              <template #reference><el-button type="danger" link>删除</el-button></template>
            </el-popconfirm>
          </template>
        </template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="filters.current" :page-size="filters.size" :total="total" :pager-count="compact?5:7" layout="total, prev, pager, next" @current-change="load" />
    </el-card>
    <el-dialog v-model="visible" :title="form.roleId ? '编辑角色' : '新增角色'" width="min(540px, 94vw)" destroy-on-close>
      <el-form label-width="90px" @submit.prevent="save">
        <el-form-item label="角色名称" required><el-input v-model.trim="form.roleName" maxlength="30" /></el-form-item>
        <el-form-item label="角色标识" required><el-input v-model.trim="form.roleKey" maxlength="50" /></el-form-item>
        <el-form-item label="排序"><el-input-number v-model="form.roleSort" :min="0" :max="9999" /></el-form-item>
        <el-form-item label="数据范围"><el-select v-model="form.dataScope" data-testid="role-scope">
          <el-option v-for="(label, key) in scopes" :key="key" :label="label" :value="key" :disabled="key === '2' && !can('system:dept:list')" />
        </el-select></el-form-item>
        <el-form-item v-if="form.dataScope === '2' && can('system:dept:list')" label="指定部门">
          <el-tree-select v-model="form.deptIds" :data="depts" node-key="id" multiple show-checkbox check-strictly />
        </el-form-item>
        <el-form-item v-if="can('system:menu:list')" label="菜单权限">
          <span class="muted">勾选页面仅授予查看权限。取消上级菜单会移除下级权限。</span>
          <el-tree ref="menuTree" :data="menus" :default-checked-keys="checked" :default-expanded-keys="checked"
            show-checkbox check-strictly node-key="id" data-testid="role-menus" @check="checkMenu" />
        </el-form-item>
        <el-form-item><el-button type="primary" native-type="submit" :loading="saving">保存角色</el-button><el-button @click="visible = false">取消</el-button></el-form-item>
      </el-form>
    </el-dialog>
  </main>
</template>

<script setup>
import { reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { can } from '@/utils/permission'
import { useCompactDirectory } from './directory'
import { getRolePage, getRoleInfo, getRoleMenus, getRoleDepts, addRole, updateRole, deleteRole, changeRoleStatus, getMenuTree } from '@/api/system'

const compact = useCompactDirectory()
const scopes = { 1: '全部数据', 2: '指定部门', 3: '本部门', 4: '本部门及下级', 5: '仅本人' }
const filters = reactive({ current: 1, size: 10, roleName: '', status: undefined })
const rows = ref([]), total = ref(0), loading = ref(false)
const menus = ref([]), checked = ref([]), depts = ref([]), menuTree = ref(null)
const visible = ref(false), saving = ref(false), form = ref({})
async function load() {
  loading.value = true
  try {
    const { data } = await getRolePage(filters)
    rows.value = data.records
    total.value = Number(data.total)
  } finally { loading.value = false }
}
function search() { filters.current = 1; return load() }
function reset() { filters.roleName = ''; filters.status = undefined; return search() }
watch(() => can('system:role:list'), allowed => { if (allowed) load() }, { immediate: true })

// The role API omits ancestors of selected nodes. Restore the path, never its siblings or actions.
function menuPaths(keys, removedId) {
  const selected = new Set(keys.map(String))
  const result = []
  function visit(node) {
    if (node.id === removedId) return false
    let included = selected.has(String(node.id))
    for (const child of node.children || []) {
      if (visit(child)) included = true
    }
    if (included) result.push(node.id)
    return included
  }
  menus.value.forEach(visit)
  return result
}
function checkMenu({ id }, { checkedKeys }) {
  const removedId = checkedKeys.includes(id) ? undefined : id
  menuTree.value.setCheckedKeys(menuPaths(checkedKeys, removedId))
}

async function open(row) {
  const id = row?.roleId
  const [detail, menu, dept] = await Promise.all([
    id && getRoleInfo(id),
    can('system:menu:list') && (id ? getRoleMenus(id) : getMenuTree()),
    can('system:dept:list') && getRoleDepts(id || 0)
  ])
  const { roleName, roleKey, roleSort = 10, dataScope = '5' } = detail?.data || {}
  form.value = { roleId: id, roleName, roleKey, roleSort, dataScope, deptIds: dept?.data?.checkedKeys }
  depts.value = dept?.data?.depts || []
  menus.value = menu?.data?.menus || menu?.data || []
  checked.value = menuPaths(menu?.data?.checkedKeys || [])
  visible.value = true
}
async function save() {
  const data = { ...form.value }
  if (!data.roleName || !data.roleKey) return ElMessage.warning('请填写角色名称和标识')
  if (data.dataScope !== '2') data.deptIds = []
  else if (data.deptIds?.length === 0) return ElMessage.warning('请至少选择一个部门')
  if (menuTree.value) data.menuIds = menuTree.value.getCheckedKeys()
  saving.value = true
  try {
    if (data.roleId) await updateRole(data)
    else await addRole({ ...data, status: '0' })
    visible.value = false
    ElMessage.success('角色已保存')
    await load()
  } finally { saving.value = false }
}
async function toggle({ roleId, status }) {
  await changeRoleStatus({ roleId, status: status === '0' ? '1' : '0' })
  await load()
}
async function remove({ roleId }) {
  await deleteRole(roleId)
  if (rows.value.length === 1 && filters.current > 1) filters.current--
  await load()
}
</script>
