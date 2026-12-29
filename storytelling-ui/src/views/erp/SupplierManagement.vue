<template>
  <MasterDataTable title="供应商" domain="supplier" :fields="fields" :api="api" enabled-status="active" disabled-status="inactive" />
</template>

<script setup>
import MasterDataTable from './MasterDataTable.vue'
import { getSupplierPage, getSupplierInfo, addSupplier, updateSupplier, deleteSupplier, updateSupplierStatus } from '@/api/erp'

const api = {
  list: getSupplierPage, detail: getSupplierInfo, create: addSupplier,
  update: updateSupplier, remove: deleteSupplier, status: updateSupplierStatus
}
const fields = [
  { key: 'supplierCode', label: '供应商编码', search: true, column: true, required: true, max: 64, width: 150 },
  { key: 'supplierName', label: '供应商名称', search: true, column: true, required: true, max: 200, width: 180 },
  { key: 'supplierType', label: '供应商类型', column: true, search: true, required: true, initial: '1',
    options: [{ label: '原材料', value: '1' }, { label: '设备', value: '2' }, { label: '服务', value: '3' }, { label: '其他', value: '4' }] },
  { key: 'status', label: '状态', column: true, search: true, required: true, initial: 'active', width: 100,
    options: [{ label: '正常', value: 'active' }, { label: '合作中', value: 'cooperation' }, { label: '停用', value: 'inactive' }] },
  { key: 'contactPerson', label: '联系人', column: true },
  { key: 'contactPhone', label: '联系电话', column: true, max: 30, width: 150 },
  { key: 'email', label: '邮箱', column: true, width: 180 },
  { key: 'taxNumber', label: '税号', max: 64 },
  { key: 'bankName', label: '开户行' },
  { key: 'bankAccount', label: '银行账户', max: 64 },
  { key: 'address', label: '地址', wide: true, max: 500 },
  { key: 'remark', label: '备注', wide: true, max: 500 }
]
</script>
