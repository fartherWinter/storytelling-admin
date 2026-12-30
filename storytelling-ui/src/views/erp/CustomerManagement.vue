<template>
  <div class="customer-management">
    <!-- 页面标题 -->
    <div class="page-header">
      <h2>客户管理</h2>
      <el-button v-if="can('erp:customer:add')" type="primary" @click="handleAdd">
        <el-icon><Plus /></el-icon>
        新增客户
      </el-button>
    </div>

    <div class="totals" v-if="statistics" data-testid="customer-totals">
      <span>客户总数 <strong>{{ statistics.totalCustomers }}</strong></span>
      <span>正常客户 <strong>{{ statistics.activeCustomers }}</strong></span>
      <span>本月新增 <strong>{{ statistics.newCustomersThisMonth }}</strong></span>
      <span>跟进次数 <strong>{{ Object.values(statistics.followupStatistics).reduce((sum, count) => sum + count, 0) }}</strong></span>
    </div>

    <!-- 搜索区域 -->
    <div class="search-area">
      <el-form :model="searchForm" inline @submit.prevent="handleSearch">
        <el-form-item label="客户名称">
          <el-input v-model="searchForm.customerName" placeholder="请输入客户名称" clearable />
        </el-form-item>
        <el-form-item label="客户类型">
          <el-select v-model="searchForm.customerType" placeholder="请选择客户类型" clearable>
            <el-option label="企业客户" value="2" />
            <el-option label="个人客户" value="1" />
            <el-option label="政府客户" value="3" />
            <el-option label="其他" value="4" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="searchForm.status" placeholder="请选择状态" clearable>
            <el-option label="正常" :value="1" />
            <el-option label="停用" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit">
            <el-icon><Search /></el-icon>
            搜索
          </el-button>
          <el-button @click="handleReset">
            <el-icon><Refresh /></el-icon>
            重置
          </el-button>
          <TableViewOptions v-model:hidden="hidden" :columns="columns" :filters="searchForm" @apply="applyFilters"/>
        </el-form-item>
      </el-form>
    </div>

    <!-- 数据表格 -->
    <div class="table-area">
      <el-table 
        :data="tableData" 
        v-loading="loading"
        empty-text="暂无匹配的客户"
      >
        <el-table-column v-for="c in columns.filter(c=>!hidden.includes(c.key))" :key="c.key"
          :prop="c.key" :label="c.label" :min-width="c.width" show-overflow-tooltip sortable>
          <template #default="{row}">
            <span v-if="c.key==='customerType'">{{getTypeText(row.customerType)}}</span>
            <span v-else-if="c.key==='createTime'">{{formatCreateTime(row)}}</span>
            <span v-else>{{row[c.key] || '—'}}</span>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{ row }">
            <el-switch
              v-model="row.status"
              :active-value="1"
              :inactive-value="0"
              :loading="statusPending.has(row.customerId)"
              :disabled="!can('erp:customer:edit') || statusPending.has(row.customerId)"
              :aria-label="`${row.customerName}状态`"
              @change="handleStatusChange(row)"
            />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="265" :fixed="isCompact ? false : 'right'">
          <template #default="{ row }">
            <el-button type="primary" link @click="handleView(row)">
              查看
            </el-button>
            <el-button link type="primary" @click="showFollowups(row)">跟进</el-button>
            <el-button v-if="can('erp:sales:list')" type="primary" link @click="$router.push({path:'/trade/sales',query:{partnerId:row.customerId}})">销售记录</el-button>
            <el-button v-if="can('erp:customer:edit')" type="primary" link @click="handleEdit(row)">
              编辑
            </el-button>
            <el-button v-if="can('erp:customer:remove')" type="danger" link @click="handleDelete(row)">
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- 分页 -->
      <div class="pagination-area">
        <el-pagination
          v-model:current-page="pagination.page"
          v-model:page-size="pagination.size"
          :page-sizes="[10, 20, 50, 100]"
          :total="pagination.total"
          :layout="isCompact ? 'total, prev, pager, next' : 'total, sizes, prev, pager, next, jumper'"
          :pager-count="isCompact ? 5 : 7"
          @size-change="handleSizeChange"
          @current-change="handleCurrentChange"
        />
      </div>
    </div>

    <!-- 客户表单对话框 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="min(600px, calc(100% - 24px))"
      :before-close="handleDialogClose"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="100px"
      >
        <el-form-item label="客户编码" prop="customerCode">
          <el-input v-model="form.customerCode" placeholder="请输入客户编码" maxlength="64" />
        </el-form-item>
        <el-row :gutter="20">
          <el-col :xs="24" :sm="12">
            <el-form-item label="客户名称" prop="customerName">
              <el-input v-model="form.customerName" placeholder="请输入客户名称" maxlength="200" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="客户类型" prop="customerType">
              <el-select v-model="form.customerType" placeholder="请选择客户类型">
                <el-option label="企业客户" value="2" />
                <el-option label="个人客户" value="1" />
                <el-option label="政府客户" value="3" />
                <el-option label="其他" value="4" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20">
          <el-col :xs="24" :sm="12">
            <el-form-item label="联系人" prop="contactPerson">
              <el-input v-model="form.contactPerson" placeholder="请输入联系人" maxlength="100" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="联系电话" prop="contactPhone">
              <el-input v-model="form.contactPhone" placeholder="请输入联系电话" maxlength="30" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20">
          <el-col :xs="24" :sm="12">
            <el-form-item label="邮箱" prop="email">
              <el-input v-model="form.email" placeholder="请输入邮箱" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="状态" prop="status">
              <el-radio-group v-model="form.status">
                <el-radio :value="1" :label="1">正常</el-radio>
                <el-radio :value="0" :label="0">停用</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="地址" prop="address">
          <el-input v-model="form.address" type="textarea" placeholder="请输入地址" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" placeholder="请输入备注" />
        </el-form-item>
      </el-form>
      <template #footer>
        <span class="dialog-footer">
          <el-button @click="handleDialogClose">取消</el-button>
          <el-button type="primary" @click="handleSubmit" :loading="submitLoading">
            确定
          </el-button>
        </span>
      </template>
    </el-dialog>

    <el-dialog v-model="followVisible" title="客户跟进" width="min(640px, calc(100% - 24px))">
      <h3>{{ followCustomer.customerName }}</h3>
      <el-form v-if="can('erp:customer:edit')" label-position="top" @submit.prevent="saveFollowup">
        <el-form-item label="跟进方式">
          <el-select v-model="followForm.followupType">
            <el-option v-for="(label, key) in methods" :label="label" :value="key" :key="key" />
          </el-select>
        </el-form-item>
        <el-form-item label="跟进内容">
          <el-input type="textarea" v-model.trim="followForm.followupContent" placeholder="记录本次沟通内容" maxlength="1000" />
        </el-form-item>
        <el-form-item label="跟进结果">
          <el-input v-model.trim="followForm.followupResult" maxlength="500" placeholder="可选" />
        </el-form-item>
        <el-button type="primary" native-type="submit" :loading="savingFollow" :disabled="!followForm.followupContent">添加跟进</el-button>
      </el-form>
      <el-divider>跟进记录</el-divider>
      <el-empty v-if="!followups.length" description="暂无跟进记录" :image-size="52" />
      <el-timeline v-else>
        <el-timeline-item v-for="item in followups" :key="item.followupId"
                          :timestamp="`${methods[item.followupType]} · ${item.followupPerson} · ${formatCreateTime(item)}`" placement="top">
          <p class="note">{{ item.followupContent }}</p>
          <small v-if="item.followupResult" class="note">结果：{{ item.followupResult }}</small>
        </el-timeline-item>
      </el-timeline>
    </el-dialog>

    <!-- 客户详情对话框 -->
    <el-dialog
      v-model="detailDialogVisible"
      title="客户详情"
      width="min(600px, calc(100% - 24px))"
    >
      <el-descriptions :column="2" border>
        <el-descriptions-item label="客户ID">{{ detailData.customerId }}</el-descriptions-item>
        <el-descriptions-item label="客户编码">{{ detailData.customerCode }}</el-descriptions-item>
        <el-descriptions-item label="客户名称">{{ detailData.customerName }}</el-descriptions-item>
        <el-descriptions-item label="客户类型">
          <el-tag :type="getTypeTagType(detailData.customerType)">{{ getTypeText(detailData.customerType) }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="联系人">{{ detailData.contactPerson }}</el-descriptions-item>
        <el-descriptions-item label="联系电话">{{ detailData.contactPhone }}</el-descriptions-item>
        <el-descriptions-item label="邮箱">{{ detailData.email }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="detailData.status === 1 ? 'success' : 'danger'">
            {{ detailData.status === 1 ? '正常' : '停用' }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ detailData.createTime }}</el-descriptions-item>
        <el-descriptions-item label="地址" :span="2">{{ detailData.address }}</el-descriptions-item>
        <el-descriptions-item label="备注" :span="2">{{ detailData.remark }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onActivated, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import TableViewOptions from './TableViewOptions.vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search, Refresh } from '@element-plus/icons-vue'
import { can } from '@/utils/permission'
import {
  getCustomerStatistics, getCustomerFollowup, addCustomerFollowup,
  getCustomerList,
  getCustomerById,
  createCustomer,
  updateCustomer,
  deleteCustomer,
  updateCustomerStatus
} from '@/api/erp'

// 响应式数据
const loading = ref(false)
const submitLoading = ref(false)
const tableData = ref([])
const hidden = ref([])
const columns = [
  {key:'customerCode',label:'客户编码',width:150},{key:'customerName',label:'客户名称',width:166},
  {key:'customerType',label:'客户类型',width:120},{key:'contactPerson',label:'联系人',width:108},
  {key:'contactPhone',label:'联系电话',width:135},{key:'email',label:'邮箱',width:155},
  {key:'address',label:'地址',width:200},{key:'createTime',label:'创建时间',width:168}
]
const statistics = ref(null)
const followVisible = ref(false)
const followCustomer = ref({})
const followups = ref([])
const savingFollow = ref(false)
const methods = { '1': '电话', '2': '邮件', '3': '拜访', '4': '其他' }
const followForm = reactive({ followupType: '1', followupContent: '', followupResult: '' })
const loadStatistics = async () => {
  try {
    statistics.value = (await getCustomerStatistics()).data
  } catch {
    statistics.value = null
  }
}
const showFollowups = async row => {
  try {
    followups.value = (await getCustomerFollowup(row.customerId)).data
    followCustomer.value = row
    Object.assign(followForm, { followupType: '1', followupContent: '', followupResult: '' })
    followVisible.value = true
  } catch {
    ElMessage.error('读取跟进记录失败')
  }
}
const saveFollowup = async () => {
  if (savingFollow.value || !followForm.followupContent) return
  savingFollow.value = true
  const customerId = followCustomer.value.customerId
  try {
    const response = await addCustomerFollowup({ customerId, ...followForm })
    if (response.data !== 1) throw new Error('未保存')
    if (customerId === followCustomer.value.customerId) {
      followForm.followupContent = ''
      followForm.followupResult = ''
    }
    loadStatistics()
    const records = await getCustomerFollowup(customerId)
    if (customerId === followCustomer.value.customerId) followups.value = records.data
  } catch {
    ElMessage.error('请刷新跟进记录确认保存结果')
  } finally {
    savingFollow.value = false
  }
}
const dialogVisible = ref(false)
const detailDialogVisible = ref(false)
const dialogTitle = ref('')
const isEdit = ref(false)
const formRef = ref()
const statusPending = reactive(new Set())
const compactMedia = window.matchMedia('(max-width: 600px)')
const isCompact = ref(compactMedia.matches)
const updateCompact = event => { isCompact.value = event.matches }

const formatCreateTime = (row) => row.createTime
  ? new Date(row.createTime).toLocaleString('zh-CN', { hour12: false })
  : ''

// 搜索表单
const searchForm = reactive({
  customerName: '',
  customerType: '',
  status: ''
})

// 分页
const pagination = reactive({
  page: 1,
  size: 10,
  total: 0
})

// 表单数据
const emptyCustomer = () => ({
  customerId: null,
  customerCode: '',
  customerName: '',
  customerType: '',
  contactPerson: '',
  contactPhone: '',
  email: '',
  address: '',
  status: 1,
  remark: ''
})
const form = reactive(emptyCustomer())

// 详情数据
const detailData = reactive({})

// 表单验证规则
const rules = {
  customerCode: [{ required: true, whitespace: true, message: '请输入客户编码', trigger: 'blur' }],
  customerName: [{ required: true, whitespace: true, message: '请输入客户名称', trigger: 'blur' }],
  customerType: [{ required: true, message: '请选择客户类型', trigger: 'change' }],
  contactPerson: [{ required: true, whitespace: true, message: '请输入联系人', trigger: 'blur' }],
  contactPhone: [
    { required: true, message: '请输入联系电话', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '请输入正确的手机号码', trigger: 'blur' }
  ],
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email', message: '请输入正确的邮箱格式', trigger: 'blur' }
  ]
}

// 获取客户列表
const getList = async () => {
  loading.value = true
  try {
    const params = {
      current: pagination.page,
      size: pagination.size,
      ...searchForm
    }
    const response = await getCustomerList(params)
    tableData.value = response.data.records
    pagination.total = response.data.total
  } catch (error) {
    ElMessage.error('获取客户列表失败')
  } finally {
    loading.value = false
  }
}

// 搜索
const handleSearch = () => {
  pagination.page = 1
  getList()
}

// 重置
const handleReset = () => applyFilters({})
const applyFilters = values => {
  Object.assign(searchForm, {
    customerName: '',
    customerType: '',
    status: ''
  },values)
  pagination.page = 1
  getList()
}

// 新增
const handleAdd = () => {
  isEdit.value = false
  dialogTitle.value = '新增客户'
  resetForm()
  dialogVisible.value = true
}

// 编辑
const handleEdit = (row) => {
  isEdit.value = true
  dialogTitle.value = '编辑客户'
  resetForm()
  for (const key of Object.keys(form)) {
    form[key] = row[key] ?? form[key]
  }
  dialogVisible.value = true
}

// 查看详情
const handleView = async (row) => {
  try {
    const response = await getCustomerById(row.customerId)
    Object.assign(detailData, response.data)
    detailDialogVisible.value = true
  } catch (error) {
    ElMessage.error('获取客户详情失败')
  }
}

// 删除
const handleDelete = async (row) => {
  try {
    await ElMessageBox.confirm(
    `确定要删除客户"${row.customerName}"吗？`,
    '提示',
    {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    }
    )
    const response = await deleteCustomer(row.customerId)
    if (response.data !== 1) throw new Error('客户未删除')
    loadStatistics()
    ElMessage.success('删除成功')
    if (tableData.value.length === 1 && pagination.page > 1) {
      pagination.page -= 1
    }
    await getList()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error('删除失败')
  }
}

// 状态变更
const handleStatusChange = async (row) => {
  statusPending.add(row.customerId)
  try {
    const response = await updateCustomerStatus(row.customerId, row.status)
    if (response.data !== 1) throw new Error('客户状态未更新')
    loadStatistics()
    ElMessage.success('状态更新成功')
  } catch (error) {
    ElMessage.error('状态更新失败')
    // 恢复原状态
    row.status = row.status === 1 ? 0 : 1
  } finally {
    statusPending.delete(row.customerId)
  }
}

// 分页大小变化
const handleSizeChange = (size) => {
  pagination.size = size
  pagination.page = 1
  getList()
}

// 当前页变化
const handleCurrentChange = (page) => {
  pagination.page = page
  getList()
}

// 提交表单
const handleSubmit = () => {
  if (submitLoading.value) return
  formRef.value.validate(async (valid) => {
    if (valid) {
      submitLoading.value = true
      try {
        if (isEdit.value) {
          const response = await updateCustomer({ ...form })
          if (response.data !== 1) throw new Error('客户未更新')
          ElMessage.success('更新成功')
        } else {
          const response = await createCustomer({ ...form })
          if (response.data !== 1) throw new Error('客户未创建')
          ElMessage.success('创建成功')
        }
        dialogVisible.value = false
        loadStatistics()
        getList()
      } catch (error) {
        ElMessage.error(isEdit.value ? '更新失败' : '创建失败')
      } finally {
        submitLoading.value = false
      }
    }
  })
}

// 关闭对话框
const handleDialogClose = () => {
  dialogVisible.value = false
  resetForm()
}

// 重置表单
const resetForm = () => {
  Object.assign(form, emptyCustomer())
  formRef.value?.clearValidate()
}

// 获取类型标签类型
const getTypeTagType = (type) => {
  const typeMap = {
    '2': 'primary',
    '1': 'success',
    '3': 'warning',
    '4': 'info'
  }
  return typeMap[type] || ''
}

// 获取类型文本
const getTypeText = (type) => {
  const typeMap = {
    '2': '企业客户',
    '1': '个人客户',
    '3': '政府客户',
    '4': '其他'
  }
  return typeMap[type] || type
}

const route=useRoute()
onMounted(() => compactMedia.addEventListener('change', updateCompact))
onActivated(async () => {
  loadStatistics()
  getList()
  if (Number(route.query.follow)) {
    try { await showFollowups((await getCustomerById(Number(route.query.follow))).data) }
    catch { ElMessage.error('客户信息暂时不可用') }
  }
})

onBeforeUnmount(() => compactMedia.removeEventListener('change', updateCompact))
</script>

<style scoped>
.totals {
  display: flex;
  flex-wrap: wrap;
  gap: 14px 30px;
  margin-bottom: 20px;
  color: #606266;
}
.note { overflow-wrap: anywhere; white-space: pre-wrap; }

.page-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}

.page-header h2 {
  margin: 0;
  color: #303133;
}

.table-area {
  min-width: 0;
}

.search-area :deep(.el-select) {
  width: 180px;
}

.pagination-area {
  margin-top: 20px;
  text-align: right;
  overflow-x: auto;
}

.dialog-footer {
  text-align: right;
}

:deep(.el-table) {
  font-size: 14px;
}

:deep(.el-table th) {
  background-color: #fafafa;
}

@media (max-width: 600px) {
  .search-area :deep(.el-form-item) {
    display: flex;
    margin-right: 0;
  }

  .search-area :deep(.el-form-item__content) {
    min-width: 0;
  }

  .search-area :deep(.el-select) {
    width: 100%;
  }
}
</style>
