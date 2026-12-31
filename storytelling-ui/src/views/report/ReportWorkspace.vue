<template>
  <section class="report-workspace" v-loading="busy">
    <header>
      <h2>报表中心</h2>
      <el-button @click="showActivity">近 30 天仓库动向</el-button>
      <el-button @click="refresh">刷新</el-button>
    </header>
    <el-drawer v-model="activityVisible" title="近 30 天仓库动向" size="min(760px, 100%)">
      <header>
        <p class="hint">按每日入账汇总，包含仓间调拨。{{ pending ? `还有 ${pending} 笔单据待同步` : '当期单据已同步' }}</p>
        <el-button @click="showActivity">更新动向</el-button>
      </header>
      <el-table :data="activity" empty-text="暂无仓库动向">
        <el-table-column prop="day" label="日期" width="120"/>
        <el-table-column prop="warehouse" label="仓库"/>
        <el-table-column prop="incoming" label="增加"/>
        <el-table-column prop="outgoing" label="减少"/>
        <el-table-column prop="net" label="净变化"/>
        <el-table-column prop="movements" label="笔数"/>
      </el-table>
    </el-drawer>
    <el-alert v-if="error" type="error" :title="error" :closable="false" />
    <el-card v-if="admin" shadow="never">
      <template #header>
        <header>
          <strong>生成报表</strong>
          <div>
            <el-button @click="edit()">新建模板</el-button>
            <el-button :disabled="!selected" @click="edit(selected)">编辑模板</el-button>
            <el-button type="danger" plain :disabled="!selected" @click="remove">删除模板</el-button>
          </div>
        </header>
      </template>
      <el-form label-position="top" @submit.prevent="generate">
        <div class="fields">
          <el-form-item label="报表模板" required>
            <el-select v-model="templateId" placeholder="请选择模板" filterable @change="resetFilters">
              <el-option v-for="item in templates" :key="item.id" :label="item.templateName" :value="item.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="报表名称" required>
            <el-input v-model.trim="reportName" placeholder="请输入报表名称" maxlength="100" />
          </el-form-item>
          <el-form-item label="导出格式">
            <el-radio-group v-model="format">
              <el-radio-button v-for="item in formats" :key="item" :value="item">{{ item.toUpperCase() }}</el-radio-button>
            </el-radio-group>
          </el-form-item>
        </div>
        <template v-if="selected">
          <p class="hint">数据源：{{ sources[selected.dataSourceType] }}<span v-if="selected.description"> · {{ selected.description }}</span></p>
          <div class="filters">
            <el-form-item :label="selected.dataSourceType === 'turnover' ? '统计日期' : selected.dataSourceType === 'fulfillment' ? '收发日期' : '创建日期'">
              <el-date-picker v-model="dates" type="daterange" value-format="YYYY-MM-DD" range-separator="至"
                start-placeholder="开始日期" end-placeholder="结束日期" />
            </el-form-item>
            <el-form-item v-if="selected.dataSourceType === 'inventory'" label="仓库 ID">
              <el-input v-model.trim="warehouseId" placeholder="全部仓库" clearable />
            </el-form-item>
            <el-form-item v-else-if="['customer','product'].includes(selected.dataSourceType)" label="业务状态">
              <el-select v-model="sourceStatus" clearable placeholder="全部状态">
                <el-option label="正常" value="1" />
                <el-option label="停用" value="0" />
              </el-select>
            </el-form-item>
          </div>
        </template>
        <el-button type="primary" native-type="submit" :disabled="!selected || !reportName" :loading="busy">生成报表</el-button>
        <el-button @click="resetFilters">清空筛选</el-button>
      </el-form>
    </el-card>
    <el-card v-if="visible" shadow="never">
      <template #header>
        <header>
          <strong>{{ admin ? '报表记录' : '我的报表' }}</strong>
          <el-input v-model.trim="query" clearable placeholder="按报表名称搜索" style="max-width: 300px"
            @clear="refresh" @keyup.enter="refresh">
            <template #append><el-button @click="refresh">查询</el-button></template>
          </el-input>
        </header>
      </template>
      <el-table :data="records" row-key="id" empty-text="暂无报表记录" data-testid="report-records">
        <el-table-column prop="reportName" label="报表名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="templateName" label="模板名称" min-width="145" show-overflow-tooltip />
        <el-table-column label="格式" width="90">
          <template #default="{ row }">{{ row.reportFormat?.toUpperCase() }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }"><el-tag :type="ready(row) ? 'success' : 'info'">{{ status(row) }}</el-tag></template>
        </el-table-column>
        <el-table-column label="生成时间" width="185">
          <template #default="{ row }">{{ row.generateTime ? new Date(row.generateTime).toLocaleString('zh-CN', { hour12: false }) : '—' }}</template>
        </el-table-column>
        <el-table-column label="下载次数" width="105">
          <template #default="{ row }"><span data-testid="download-count">{{ row.downloadCount ?? 0 }}</span></template>
        </el-table-column>
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link :disabled="!ready(row)" @click="download(row)">下载</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
    <el-dialog v-model="editing" :title="draft.id ? '编辑模板' : '新建模板'" width="min(480px, 94vw)" destroy-on-close>
      <el-form label-position="top" @submit.prevent="save">
        <el-form-item label="模板名称" required><el-input v-model.trim="draft.templateName" maxlength="100" /></el-form-item>
        <el-form-item label="业务数据源" required>
          <el-select v-model="draft.dataSourceType">
            <el-option v-for="(label, key) in sources" :key="key" :label="label" :value="key" />
          </el-select>
        </el-form-item>
        <el-form-item label="模板说明"><el-input v-model.trim="draft.description" type="textarea" maxlength="400" /></el-form-item>
        <el-button type="primary" native-type="submit" :disabled="!draft.templateName" :loading="busy">保存模板</el-button>
      </el-form>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { can } from '@/utils/permission'
import { get } from '@/api/chronos'
import {
  listCenterTemplates, createTemplate, updateTemplate, deleteCenterTemplate,
  generateReport, listCenterReports, downloadReport
} from '@/api/report'

const sources = { customer: '客户', product: '商品', inventory: '库存', purchase: '采购订单明细',
  sale: '销售订单明细', fulfillment: '采销履约', aging: '往来账龄', turnover: '库存周转' }
const formats = ['xlsx', 'csv', 'pdf']
const admin = computed(() => can('*:*:*'))
const visible = computed(() => can('report:center:view'))
const templates = ref([])
const activity = ref([]), activityVisible = ref(false), pending = ref(0)
async function showActivity() {
  await perform(async () => {
    const path = '/report/api/inventory-activity'
    const [rows, count] = await Promise.all([get(path), get(`${path}/pending`)])
    activity.value = rows
    pending.value = count
    activityVisible.value = true
  })
}
const templateId = ref(null)
const selected = computed(() => templates.value.find(item => item.id === templateId.value))
const records = ref([])
const editing = ref(false)
const draft = ref({})
const busy = ref(false)
const error = ref('')
const reportName = ref('')
const format = ref('xlsx')
const query = ref('')
const dates = ref([])
const sourceStatus = ref('')
const warehouseId = ref('')
const expired = row => row.expireTime && new Date(row.expireTime) < new Date()
const ready = row => String(row.status) === '1' && !expired(row)
const status = row => expired(row) ? '已过期' : ({ 0: '生成中', 1: '已完成', 2: '生成失败' })[row.status] || '未知'

async function perform(operation) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await operation()
  } catch (e) {
    if (!['RequestError', 'SessionExpired'].includes(e.name)) error.value = '报表操作失败，请刷新记录后重试'
  } finally {
    busy.value = false
  }
}
async function loadTemplates() {
  templates.value = (await listCenterTemplates()).data || []
  if (!selected.value) templateId.value = templates.value[0]?.id ?? null
}
async function loadRecords() {
  records.value = (await listCenterReports({ reportName: query.value || undefined })).data || []
}
function refresh() {
  if (!visible.value) return
  return perform(async () => {
    if (admin.value) await loadTemplates()
    await loadRecords()
  })
}
watch([visible, admin], refresh, { immediate: true })

function resetFilters() {
  dates.value = []
  sourceStatus.value = ''
  warehouseId.value = ''
}
function edit(template) {
  draft.value = template ? { ...template } : { templateName: '', dataSourceType: 'customer', description: '' }
  editing.value = true
}
function save() {
  if (!draft.value.templateName) return
  perform(async () => {
    const input = { ...draft.value, templateType: draft.value.dataSourceType }
    const saved = input.id ? await updateTemplate(input.id, input) : await createTemplate(input)
    templateId.value = saved.data.id
    editing.value = false
    resetFilters()
    await loadTemplates()
    ElMessage.success('模板已保存')
  })
}
async function remove() {
  const { id, templateName } = selected.value
  const confirmed = await ElMessageBox.confirm(`确定删除模板“${templateName}”？`, '删除模板', {
    type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消'
  }).catch(() => false)
  if (!confirmed) return
  perform(async () => {
    await deleteCenterTemplate(id)
    resetFilters()
    await loadTemplates()
    ElMessage.success('模板已删除')
  })
}
function generate() {
  if (!selected.value || !reportName.value) return
  const params = {}
  if (dates.value?.length === 2) [params.from, params.to] = dates.value
  if (selected.value.dataSourceType === 'inventory' && warehouseId.value) {
    if (!/^[1-9]\d{0,18}$/.test(warehouseId.value)) return ElMessage.warning('请填写有效的仓库 ID')
    params.warehouseId = warehouseId.value
  } else if (sourceStatus.value && ['customer','product'].includes(selected.value.dataSourceType)) params.status = sourceStatus.value
  perform(async () => {
    await generateReport({ templateId: templateId.value, reportName: reportName.value, reportFormat: format.value, params })
    query.value = ''
    await loadRecords()
    ElMessage.success('报表已生成')
  })
}
function download(row) {
  perform(async () => {
    await downloadReport(row.id, row.reportName, row.reportFormat)
    await loadRecords()
  })
}
</script>

<style scoped>
.report-workspace { display: grid; gap: 18px; min-width: 0; }
header { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px; }
h2 { margin: 0; }
.el-card { min-width: 0; }
.fields, .filters { display: grid; gap: 16px; grid-template-columns: repeat(3, minmax(200px, 1fr)); }
.filters { grid-template-columns: minmax(290px, 420px) minmax(160px, 240px); }
.hint { margin: 0 0 16px; color: var(--el-text-color-secondary); overflow-wrap: anywhere; }
.el-select, .filters :deep(.el-range-editor) { width: 100%; min-width: 0; }
@media (max-width: 1000px) {
  .fields, .filters { grid-template-columns: minmax(0,1fr); gap: 0; }
}
</style>
