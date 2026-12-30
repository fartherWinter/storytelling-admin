<template>
  <section class="stock">
    <header>
      <h2>库存管理</h2>
      <div class="actions">
        <el-button @click="showWarnings">库存预警 · {{ totals.warningCount ?? '—' }}</el-button>
        <el-button v-if="can('erp:inventory:stocktake')" :disabled="!warehouses.length" @click="open('stocktake')">盘点</el-button>
        <el-button v-if="can('erp:inventory:adjust')" :disabled="!warehouses.length" @click="open('adjust')">调整</el-button>
        <el-button v-if="can('erp:inventory:adjust')" :disabled="!warehouses.length" @click="open('out')">出库</el-button>
        <el-button v-if="can('erp:inventory:adjust')" :disabled="!warehouses.length" type="primary" @click="open('in')"><el-icon><Plus /></el-icon>入库</el-button>
      </div>
    </header>
    <div class="metrics">
      <span>商品种类 <strong>{{ totals.productCount ?? '—' }}</strong></span>
      <span>库存总量 <strong>{{ totals.totalQuantity ?? '—' }}</strong></span>
      <span>达到下限 <strong>{{ totals.statusDistribution?.['1'] ?? '—' }}</strong></span>
      <span>达到上限 <strong>{{ totals.statusDistribution?.['2'] ?? '—' }}</strong></span>
    </div>
    <el-form inline class="filters" @submit.prevent="search">
      <el-form-item label="商品编码"><el-input v-model.trim="filters.productCode" placeholder="请输入商品编码" clearable /></el-form-item>
      <el-form-item label="商品名称"><el-input v-model.trim="filters.productName" placeholder="请输入商品名称" clearable /></el-form-item>
      <el-form-item label="仓库">
        <el-select v-model="filters.warehouseId" placeholder="全部仓库" clearable>
          <el-option v-for="w in warehouses" :key="w.id" :value="w.id" :label="w.warehouseName" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="filters.status" placeholder="全部状态" clearable>
          <el-option v-for="(name, key) in states" :key="key" :label="name" :value="key" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">搜索</el-button>
        <el-button @click="filters = {}; search()">重置</el-button>
        <TableViewOptions v-if="!compact" v-model:hidden="hidden" :columns="columns" :filters="filters" @apply="filters=$event;search()"/>
      </el-form-item>
    </el-form>
    <div v-if="compact" v-loading="loading" data-testid="stock-table">
      <p v-if="!rows.length && !loading">{{listError || '暂无库存记录'}}</p>
      <div v-for="row in rows" :key="row.inventoryId" class="stock-card">
        <header><strong>{{row.productName}}</strong><b>可用 {{row.availableQuantity}} {{row.unit}}</b></header>
        <small>{{row.productCode}} · {{row.warehouseName}} · {{states[row.status]}}</small>
        <p>账面 {{row.quantity}}　锁定 {{row.lockedQuantity}}　预警 {{row.minStock}} – {{row.maxStock}}</p>
        <el-button link type="primary" @click="showHistory(row)">查看流水</el-button>
        <el-button link type="primary" @click="$router.push({path:'/erp/planning',query:{product:row.productId,[row.status==='2'?'source':'target']:row.warehouseId}})">补货计划</el-button>
        <el-button v-if="can('erp:inventory:transfer')" link type="primary" @click="open('transfer',row)">调拨</el-button>
      </div>
    </div>
    <el-table v-else v-loading="loading" :data="rows" row-key="inventoryId" :empty-text="listError || '暂无库存记录'" data-testid="stock-table">
      <el-table-column v-for="c in columns.filter(c=>!hidden.includes(c.key))" :key="c.key" :prop="c.key"
        :label="c.label" :min-width="c.width" sortable :align="c.numeric?'right':'left'" show-overflow-tooltip>
        <template #default="{row}">
          <strong v-if="c.key==='quantity'" data-testid="balance">{{ row.quantity }}</strong>
          <span v-else-if="c.key==='minStock'">{{row.minStock}} – {{row.maxStock}}</span>
          <span v-else-if="c.key==='status'" class="status-chip" :class="{warn:row.status!=='0'}">{{ states[row.status] }}</span>
          <span v-else>{{row[c.key]}}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" :fixed="compact ? false : 'right'" :width="compact ? 235 : 228">
        <template #default="{row}">
          <el-button type="primary" link @click="showHistory(row)">流水</el-button>
          <el-button v-if="can('erp:inventory:adjust')" type="primary" link @click="open('adjust', row)">调整</el-button>
          <el-button v-if="can('erp:inventory:transfer')" type="primary" link @click="open('transfer', row)">调拨</el-button>
          <el-button v-if="can('erp:inventory:stocktake')" type="primary" link @click="open('stocktake', row)">盘点</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pagination">
      <el-pagination v-model:current-page="current" v-model:page-size="size" :total="total" :page-sizes="[10, 20, 50]"
                     :layout="compact ? 'total, prev, pager, next' : 'total, sizes, prev, pager, next'"
                     :pager-count="compact ? 5 : 7" @current-change="load" @size-change="search" />
    </div>

    <el-dialog v-model="visible" :title="titles[mode]" width="min(660px, calc(100% - 24px))" destroy-on-close
               :show-close="!saving" :close-on-click-modal="false" :close-on-press-escape="!saving">
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="业务编号" required>
          <el-input v-model.trim="businessNo" maxlength="80" placeholder="同一笔业务重试请使用相同编号" data-testid="business-no" />
        </el-form-item>
        <div v-for="(line, index) in lines" :key="line.key" class="line">
          <el-form-item label="商品" required :class="{wide: mode !== 'stocktake'}">
            <el-select v-model="line.productId" placeholder="选择商品或输入完整编码" filterable remote :remote-method="loadProducts" :loading="finding"
                       :disabled="line.fixed" @focus="loadProducts('')" data-testid="stock-product">
              <el-option v-for="p in options" :key="p.productId" :value="p.productId" :label="`${p.productCode} · ${p.productName}`" />
            </el-select>
          </el-form-item>
          <el-form-item :label="mode === 'transfer' ? '调出仓库' : '仓库'" required>
            <el-select v-model="line.warehouseId" placeholder="选择仓库" :disabled="line.fixed" data-testid="stock-warehouse">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.warehouseName" :value="w.id" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="mode === 'transfer'" label="调入仓库" required>
            <el-select v-model="line.targetWarehouseId" placeholder="选择目标仓库" data-testid="target-warehouse">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.warehouseName" :value="w.id" :disabled="w.id === line.warehouseId" />
            </el-select>
          </el-form-item>
          <el-form-item :label="absolute ? '实际库存（调整后总量）' : `${titles[mode]}数量`" required>
            <el-input-number v-model="line.quantity" :min="absolute ? 0 : 1" :max="2147483647" :precision="0" data-testid="stock-quantity" />
          </el-form-item>
          <el-form-item v-if="line.before !== undefined" label="原账面数量">{{ line.before }}</el-form-item>
          <el-button v-if="lines.length > 1" type="danger" link @click="lines.splice(index, 1)">移除此行</el-button>
        </div>
        <el-button v-if="mode === 'stocktake'" :disabled="lines.length >= 50" @click="lines.push(newLine())">添加盘点行</el-button>
        <el-form-item label="原因" class="reason">
          <el-input v-model.trim="reason" :maxlength="200" placeholder="填写本次库存变动原因" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="visible = false" :disabled="saving">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">{{ mode === 'transfer' ? '提交审批' : `确认${titles[mode]}` }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="historyVisible" title="库存流水" width="min(1000px, calc(100% - 24px))">
      <p>{{ historyTitle }}</p>
      <el-table :data="history" max-height="420" border>
        <el-table-column label="时间" width="168"><template #default="{row}">{{ new Date(row.operationTime).toLocaleString('zh-CN', { hour12: false }) }}</template></el-table-column>
        <el-table-column label="操作" width="90"><template #default="{row}">{{ operations[row.operationType] }}</template></el-table-column>
        <el-table-column prop="beforeQuantity" label="变动前" width="84" />
        <el-table-column prop="changeQuantity" label="增减量" width="84" />
        <el-table-column prop="afterQuantity" label="变动后" width="84" />
        <el-table-column prop="operatorName" label="操作人" width="105" />
        <el-table-column prop="documentNumber" label="业务编号" min-width="180" show-overflow-tooltip />
        <el-table-column prop="reason" label="原因" min-width="140" show-overflow-tooltip />
      </el-table>
    </el-dialog>
    <el-dialog v-model="warningsVisible" title="库存预警" width="min(800px, calc(100% - 24px))">
      <el-table :data="warnings" border max-height="420" empty-text="当前没有库存预警">
        <el-table-column prop="productName" label="商品" min-width="140" />
        <el-table-column prop="warehouseName" label="仓库" width="100" />
        <el-table-column prop="availableQuantity" label="可用" width="90" />
        <el-table-column prop="minStock" label="下限" width="90" />
        <el-table-column prop="maxStock" label="上限" width="90" />
        <el-table-column label="状态"><template #default="{row}">{{ states[row.status] }}</template></el-table-column>
      </el-table>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, onActivated, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { get, post, planUrl } from '@/api/chronos'
import { ElMessage } from 'element-plus'
import { can } from '@/utils/permission'
import TableViewOptions from './TableViewOptions.vue'
import {
  getInventoryPage, getInventoryStatistics, getInventoryHistory, getInventoryAlerts, getWarehouses,
  getStockProducts, adjustInventory, adjustProductStock, stocktakeInventory
} from '@/api/erp'

const titles = { in: '入库', out: '出库', adjust: '调整', transfer: '调拨', stocktake: '盘点' }
const router = useRouter()
const route = useRoute()
const operations = { 1: '入库', 2: '出库', 3: '调拨', 4: '盘点', 7: '调整' }
const states = { '0': '正常', '1': '库存不足', '2': '库存过高' }
const hidden = ref([])
const columns = [
  {key:'productCode',label:'商品编码',width:150},{key:'productName',label:'商品名称',width:170},
  {key:'warehouseName',label:'仓库',width:100},{key:'quantity',label:'账面库存',width:120,numeric:true},
  {key:'availableQuantity',label:'可用',width:95,numeric:true},{key:'lockedQuantity',label:'锁定',width:95,numeric:true},
  {key:'unit',label:'单位',width:90},{key:'minStock',label:'预警区间',width:130},{key:'status',label:'状态',width:115}
]
const media = window.matchMedia('(max-width: 680px)')
const compact = ref(media.matches)
const resize = event => { compact.value = event.matches }
const current = ref(1), size = ref(10), total = ref(0)
const rows = ref([]), warehouses = ref([]), filters = ref({}), totals = ref({}), listError = ref('')
const loading = ref(false), saving = ref(false), visible = ref(false), finding = ref(false)
const historyVisible = ref(false), history = ref([]), historyTitle = ref('')
const warningsVisible = ref(false), warnings = ref([])
const mode = ref('in'), businessNo = ref(''), reason = ref(''), lines = ref([]), options = ref([])
const absolute = computed(() => ['stocktake', 'adjust'].includes(mode.value))
let revision = 0, query = 0
async function load() {
  const version = ++revision
  loading.value = true
  try {
    const { data } = await getInventoryPage({ ...filters.value, current: current.value, size: size.value })
    if (version !== revision) return
    rows.value = data.records
    total.value = data.total
    listError.value = ''
  } catch {
    if (version !== revision) return
    listError.value = '加载失败，请重新搜索'
    rows.value = []
    total.value = 0
  } finally {
    if (version === revision) loading.value = false
  }
}
function search() { current.value = 1; load() }
async function summary() {
  try { totals.value = (await getInventoryStatistics()).data } catch { totals.value = {} }
}
async function loadProducts(keyword) {
  const version = ++query
  finding.value = true
  try {
    const { data } = await getStockProducts({ productCode: keyword.trim() })
    if (version !== query) return
    const retained = options.value.filter(p => lines.value.some(line => line.productId === p.productId))
    const enabled = data.records.filter(p => p.status === 1)
    options.value = [...new Map([...retained, ...enabled].map(p => [p.productId, p])).values()]
  } catch {
    ElMessage.error('商品加载失败')
  } finally {
    if (version === query) finding.value = false
  }
}
function newLine(row) {
  return {
    key: crypto.randomUUID(), fixed: !!row, productId: row?.productId,
    warehouseId: row?.warehouseId ?? warehouses.value.find(w => w.isDefault === 1)?.id,
    quantity: absolute.value ? row?.quantity : 1, before: row?.quantity
  }
}
function open(action, row) {
  if (!warehouses.value.length) return ElMessage.warning('没有可用仓库，请刷新后重试')
  mode.value = action
  businessNo.value = crypto.randomUUID()
  reason.value = ''
  lines.value = [newLine(row)]
  options.value = row ? [row] : []
  visible.value = true
  if (!row) loadProducts('')
}
async function submit() {
  if (saving.value) return
  if (!/^[A-Za-z0-9._:-]{1,80}$/.test(businessNo.value)) return ElMessage.warning('业务编号限字母、数字、点、横线、下划线及冒号')
  const batch = lines.value.map(({productId, warehouseId, targetWarehouseId, quantity}) => ({
    businessNo: businessNo.value, reason: reason.value, productId, warehouseId, targetWarehouseId, quantity
  }))
  if (batch.some(line => !line.productId || !line.warehouseId || !Number.isInteger(line.quantity))) {
    return ElMessage.warning('请选择商品、仓库并填写数量')
  }
  const line = batch[0]
  if (mode.value === 'transfer' && !line.targetWarehouseId) return ElMessage.warning('请选择调入仓库')
  saving.value = true
  try {
    let response
    if (mode.value === 'stocktake') response = await stocktakeInventory(batch)
    else if (mode.value === 'transfer') {
      if (!reason.value.trim()) return ElMessage.warning('请填写调拨原因')
      const { revision } = await get('/erp/inventory/replay', { productId:line.productId })
      const plan = await post(planUrl, { ...line, revision })
      visible.value = false
      try {
        await post(`${planUrl}/${plan.id}/submit`)
        ElMessage.success('已提交审批，库存尚未变动')
      } finally {
        await router.push({ path:'/erp/chronos', query:{ tab:'plans', product:line.productId } })
      }
      return
    }
    else if (mode.value === 'adjust') response = await adjustInventory(line)
    else response = await adjustProductStock(line.productId, { ...line, type: mode.value })
    if (response.data !== batch.length) return ElMessage.error('库存未全部更新，请核对流水')
    visible.value = false
    ElMessage.success(`${titles[mode.value]}成功`)
    current.value = 1
    await Promise.all([load(), summary()])
  } catch {
    // Keep the same business number after an uncertain response so a retry is safe.
  } finally { saving.value = false }
}
async function showHistory(row) {
  try {
    history.value = (await getInventoryHistory(row.productId, { warehouseId: row.warehouseId })).data
    historyTitle.value = `${row.productName} · ${row.warehouseName}`
    historyVisible.value = true
  } catch { ElMessage.error('读取库存流水失败') }
}
async function showWarnings() {
  try {
    const { data } = await getInventoryAlerts()
    warnings.value = [...data.lowStockList, ...data.highStockList]
    warningsVisible.value = true
  } catch { ElMessage.error('读取库存预警失败') }
}
onActivated(async () => {
  load()
  summary()
  try { warehouses.value = (await getWarehouses()).data } catch { ElMessage.error('读取仓库失败') }
  if (route.path==='/erp/inventory' && route.query.new === 'in' && can('erp:inventory:adjust') && warehouses.value.length) {
    open('in')
    const warehouse = Number(route.query.warehouse)
    if (warehouses.value.some(w=>w.id===warehouse)) lines.value[0].warehouseId = warehouse
    router.replace({path:route.path})
  }
})
onMounted(() => media.addEventListener('change', resize))
onBeforeUnmount(() => media.removeEventListener('change', resize))
</script>

<style scoped>
.warn {color:#b45114}
.stock-card {border-top:1px solid var(--line);padding:16px 0;overflow-wrap:anywhere}
.stock-card header {margin-bottom:6px}.stock-card b{color:var(--brand)}
.stock-card small,.stock-card p {font-size:13px;color:var(--slate)}
header, .metrics, .actions { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; }
header { justify-content: space-between; margin-bottom: 20px; }
h2 { margin: 0; color: #303133; }
.actions :deep(.el-button) { margin: 0; }
.metrics { margin-bottom: 20px; }
.filters :deep(.el-input), .filters :deep(.el-select) { width: 172px; }
.pagination { margin-top: 16px; overflow-x: auto; }
.line { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); column-gap: 18px; border-top: 1px solid #ebeef5; padding: 14px 0; }
.line :deep(.el-select), .line :deep(.el-input-number) { width: 100%; }
.wide { grid-column: 1 / -1; }
.reason { margin-top: 14px; }
@media (max-width: 680px) {
  .actions { gap:6px; }
  .actions :deep(.el-button) { padding-inline:10px; }
  .filters :deep(.el-form-item) { display: flex; margin-right: 0; }
  .filters :deep(.el-input), .filters :deep(.el-select) { width: 100%; }
  .line { grid-template-columns: 1fr; }
}
</style>
