<template>
  <section class="master-data">
    <header>
      <h2>{{ title }}管理</h2>
      <el-button type="primary" v-if="allowed('add')" @click="open('add')"><el-icon><Plus /></el-icon>新增{{ title }}</el-button>
    </header>
    <el-form class="filters" inline @submit.prevent="search">
      <el-form-item v-for="field in searchable" :key="field.key" :label="field.label">
        <el-select v-if="field.options" v-model="filters[field.key]" clearable :placeholder="`全部${field.label}`">
          <el-option v-for="option in field.options" :key="option.value" v-bind="option" />
        </el-select>
        <el-input v-else v-model.trim="filters[field.key]" clearable :placeholder="`请输入${field.label}`" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">搜索</el-button>
        <el-button @click="reset">重置</el-button>
        <TableViewOptions v-model:hidden="hidden" :columns="columns" :filters="filters" @apply="filters=$event;search()"/>
      </el-form-item>
    </el-form>
    <el-table :data="rows" :row-key="idKey" v-loading="loading" :empty-text="error || '暂无数据'" :data-testid="`${domain}-table`">
      <el-table-column v-for="field in visibleColumns" :key="field.key" sortable :label="field.label" :prop="field.key" :min-width="Math.max(100,field.width || 130)" show-overflow-tooltip>
        <template #default="{ row }">
          <el-tag v-if="field.key === 'status'" :type="row.status === disabledStatus ? 'info' : 'success'">{{ display(field, row) }}</el-tag>
          <span v-else>{{ display(field, row) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" :width="actionWidth" :fixed="compact ? false : 'right'">
        <template #default="{ row }">
          <el-button type="primary" link @click="open('view', row)">查看</el-button>
          <el-button v-if="purchases" type="primary" link @click="$router.push({path:'/trade/purchases',query:{partnerId:row.supplierId}})">采购记录</el-button>
          <el-button type="primary" link v-if="allowed('edit')" @click="open('edit', row)">编辑</el-button>
          <el-button type="primary" link v-if="allowed('edit')" :disabled="saving" @click="changeStatus(row)">{{ row.status === disabledStatus ? '启用' : '停用' }}</el-button>
          <el-button type="danger" link v-if="allowed('remove')" :disabled="saving" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pagination">
      <el-pagination v-model:current-page="current" v-model:page-size="size" :page-sizes="[10, 20, 50]" :total="total"
                     :layout="compact ? 'total, prev, pager, next' : 'total, sizes, prev, pager, next'"
                     :pager-count="compact ? 5 : 7" @current-change="load" @size-change="search" />
    </div>
    <el-dialog v-model="visible" :title="dialogTitle" width="min(680px, calc(100% - 24px))" destroy-on-close>
      <el-descriptions v-if="mode === 'view'" :column="compact ? 1 : 2" border>
        <el-descriptions-item v-for="field in fields" :key="field.key" :label="field.label" :span="field.wide ? 2 : 1">
          {{ display(field, form) }}
        </el-descriptions-item>
      </el-descriptions>
      <el-form v-else ref="editor" :model="form" label-position="top" @submit.prevent="save">
        <div class="form-grid">
          <el-form-item v-for="field in fields" :key="field.key" :label="field.label" :prop="field.key" :class="{wide: field.wide}"
                        :rules="field.required ? [{ required: true, message: `请填写${field.label}` }] : []">
            <el-select v-if="field.options" v-model="form[field.key]" :placeholder="`请选择${field.label}`" :data-testid="field.key">
              <el-option v-for="option in field.options" :key="option.value" v-bind="option" />
            </el-select>
            <el-input-number v-else-if="field.number" v-model="form[field.key]" :precision="field.money ? 2 : 0" :min="0" :max="field.money ? 99999999999999.99 : 2147483647"
                             :controls="false" :data-testid="field.key" />
            <el-input v-else v-model.trim="form[field.key]" :type="field.wide ? 'textarea' : 'text'" :maxlength="field.max || 100"
                      :placeholder="`请输入${field.label}`" :data-testid="field.key" />
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="visible = false">{{ mode === 'view' ? '关闭' : '取消' }}</el-button>
        <el-button v-if="mode !== 'view'" type="primary" :loading="saving" @click="save">确定</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, ref, onMounted, onBeforeUnmount } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { can } from '@/utils/permission'
import TableViewOptions from './TableViewOptions.vue'

const props = defineProps({
  title: String, domain: String, fields: Array, api: Object,
  enabledStatus: [Number, String], disabledStatus: [Number, String], validate: Function
})
const idKey = `${props.domain}Id`
const nameKey = `${props.domain}Name`
const allowed = permission => can(`erp:${props.domain}:${permission}`)
const columns = computed(() => props.fields.filter(field => field.column))
const hidden = ref([])
const visibleColumns = computed(() => columns.value.filter(field=>!hidden.value.includes(field.key)))
const searchable = computed(() => props.fields.filter(field => field.search))
const purchases = computed(() => props.domain === 'supplier' && can('erp:purchase:list'))
const actionWidth = computed(() => 62 + (purchases.value ? 74 : 0) + (allowed('edit') ? 95 : 0) + (allowed('remove') ? 48 : 0))
const media = window.matchMedia('(max-width: 680px)')
const compact = ref(media.matches)
const resize = event => { compact.value = event.matches }
const current = ref(1), size = ref(10), total = ref(0)
const filters = ref({}), rows = ref([]), form = ref({}), editor = ref()
const visible = ref(false), mode = ref(''), loading = ref(false), saving = ref(false), error = ref('')
const dialogTitle = computed(() => ({ add: '新增', edit: '编辑', view: '查看' })[mode.value] + props.title)
let revision = 0

function display(field, row) {
  const value = row[field.key]
  if (value == null || value === '') return '—'
  if (field.money) return Number(value).toFixed(2)
  return field.options?.find(option => option.value === value)?.label ?? value
}
async function load() {
  const version = ++revision
  loading.value = true
  try {
    const { data } = await props.api.list({ ...filters.value, current: current.value, size: size.value })
    if (version !== revision) return
    rows.value = data.records
    total.value = data.total
    error.value = ''
  } catch {
    if (version !== revision) return
    rows.value = []
    total.value = 0
    error.value = '加载失败，请重新搜索'
  } finally {
    if (version === revision) loading.value = false
  }
}
function search() {
  current.value = 1
  load()
}
function reset() {
  filters.value = {}
  search()
}
async function open(nextMode, row) {
  try {
    const data = row ? (await props.api.detail(row[idKey])).data : {}
    if (!data) throw new Error('记录不存在')
    form.value = Object.fromEntries(props.fields.map(field => [field.key, data[field.key] ?? field.initial ?? '']))
    if (row) form.value[idKey] = data[idKey]
    mode.value = nextMode
    visible.value = true
  } catch {
    ElMessage.error(`无法获取${props.title}信息`)
  }
}
async function write(operation, message, after) {
  if (saving.value) return
  saving.value = true
  try {
    const response = await operation()
    if (response.data !== 1) throw new Error('记录未更新，请刷新后重试')
    after?.()
    ElMessage.success(message)
    await load()
  } catch (cause) {
    if (cause.message === '记录未更新，请刷新后重试') ElMessage.error(cause.message)
  } finally {
    saving.value = false
  }
}
async function save() {
  if (saving.value || !(await editor.value.validate().catch(() => false))) return
  const message = props.validate?.(form.value)
  if (message) return ElMessage.warning(message)
  const operation = mode.value === 'add' ? props.api.create : props.api.update
  await write(() => operation({ ...form.value }), '保存成功', () => {
    visible.value = false
    if (mode.value === 'add') { filters.value = {}; current.value = 1 }
  })
}
function changeStatus(row) {
  const next = row.status === props.disabledStatus ? props.enabledStatus : props.disabledStatus
  return write(() => props.api.status(row[idKey], next), '状态已更新')
}
async function remove(row) {
  const ok = await ElMessageBox.confirm(`确定删除“${row[nameKey]}”？`, `删除${props.title}`, {
    type: 'warning', confirmButtonText: '确定', cancelButtonText: '取消'
  }).catch(() => false)
  if (!ok) return
  await write(() => props.api.remove(row[idKey]), '删除成功', () => {
    if (rows.value.length === 1 && current.value > 1) current.value--
  })
}
onMounted(() => { media.addEventListener('change', resize); load() })
onBeforeUnmount(() => media.removeEventListener('change', resize))
</script>

<style scoped>
header { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 20px; }
h2 { color: #303133; margin: 0; }
.filters :deep(.el-select), .filters :deep(.el-input) { width: 176px; }
.pagination { margin-top: 16px; overflow-x: auto; }
.form-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); column-gap: 18px; }
.form-grid :deep(.el-select), .form-grid :deep(.el-input-number) { width: 100%; }
.form-grid :deep(.el-input-number .el-input__inner) { text-align: left; }
.wide { grid-column: 1 / -1; }
@media (max-width: 680px) {
  .form-grid { grid-template-columns: 1fr; }
  .filters :deep(.el-form-item) { display: flex; margin-right: 0; }
  .filters :deep(.el-select), .filters :deep(.el-input) { width: 100%; }
}
</style>
