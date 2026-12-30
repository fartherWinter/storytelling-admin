<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { get, type Actual, type Comparison, type Warehouse } from '@/api/chronos'
import { reconcile } from './reconcile'
import StockReview from './StockReview.vue'

const visible=ref(false)
const review=ref<{revision:number;quantity:number;days:ReturnType<typeof reconcile>}>()
async function open(id:string,branchId:string){
  try{
    const comparison=await get<Comparison>(`/erp/simulations/${id}/compare`)
    const {productId,revision,assumptions}=comparison.input
    const branch=comparison.branches.find(b=>b.id===branchId)
    if(!branch)throw new Error('缺少分支')
    const [days,warehouses,replay]=await Promise.all([
      get<Actual[]>(`/erp/simulations/${id}/branches/${branchId}/review`),
      get<Warehouse[]>('/erp/inventory/warehouses'),
      get<{positions:Record<string,{quantity:number}>}>('/erp/inventory/replay',{productId,revision})])
    const balances=Object.fromEntries(Object.entries(replay.positions).map(([key,s])=>[key,s.quantity]))
    review.value={revision,quantity:branch.result.quantity,
      days:reconcile(days,branch.result,{revision,legs:[],balances},assumptions,warehouses)}
    visible.value=true
  }catch{ElMessage.warning('无法加载预测和实绩，请刷新后重试')}
}
defineExpose({open})
</script>
<template>
  <el-drawer v-model="visible" title="预测与实绩" size="min(640px,100%)" destroy-on-close append-to-body>
    <StockReview v-if="review" v-bind="review"/>
  </el-drawer>
</template>
