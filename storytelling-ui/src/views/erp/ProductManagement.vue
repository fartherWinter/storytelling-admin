<template>
  <MasterDataTable title="商品" domain="product" :fields="fields" :api="api" :validate="validate" :enabled-status="1" :disabled-status="0" />
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import MasterDataTable from './MasterDataTable.vue'
import { getProductPage, getProductInfo, addProduct, updateProduct, deleteProduct, updateProductStatus, getProductCategories } from '@/api/erp'

const api = {
  list: getProductPage, detail: getProductInfo, create: addProduct,
  update: updateProduct, remove: deleteProduct, status: updateProductStatus
}
const categories = ref([])
const fields = computed(() => [
  { key: 'productCode', label: '商品编码', search: true, column: true, required: true, max: 64, width: 150 },
  { key: 'productName', label: '商品名称', search: true, column: true, required: true, max: 200, width: 180 },
  { key: 'categoryId', label: '商品分类', search: true, column: true, required: true, options: categories.value },
  { key: 'unit', label: '单位', column: true, max: 20, width: 80 },
  { key: 'purchasePrice', label: '采购价', number: true, money: true, initial: 0, required: true, column: true },
  { key: 'salePrice', label: '销售价', number: true, money: true, initial: 0, required: true, column: true },
  { key: 'minStock', label: '库存下限', number: true, initial: 0, required: true, column: true, width: 100 },
  { key: 'maxStock', label: '库存上限', number: true, initial: 1000, required: true, column: true, width: 100 },
  { key: 'specification', label: '规格型号', max: 200, column: true },
  { key: 'status', label: '状态', search: true, column: true, required: true, width: 96, initial: 1,
    options: [{ label: '正常', value: 1 }, { label: '停用', value: 0 }] },
  { key: 'remark', label: '备注', wide: true, max: 500 }
])
function validate(row) {
  if (row.minStock >= row.maxStock) return '库存上限必须大于库存下限'
}
onMounted(async () => {
  try {
    const { data } = await getProductCategories()
    categories.value = data.map(item => ({ value: item.categoryId, label: item.categoryName }))
  } catch {
    ElMessage.error('商品分类加载失败，请刷新页面')
  }
})
</script>
