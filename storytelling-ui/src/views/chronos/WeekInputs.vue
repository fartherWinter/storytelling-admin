<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { get, planningUrl, type Day, type Origin, type Product, type Warehouse } from '@/api/chronos'
import { fields, sourceLabel } from './planning'
import DemandPanel from './DemandPanel.vue'

const props=defineProps<{ product?:Product; source:Warehouse; target:Warehouse; days:Day[]
  historical:boolean; origin?:Origin; schedule?:Day[]; disabled?:boolean }>()
const emit=defineEmits<{ 'update:origin':[value:Origin|undefined]; 'update:schedule':[value:Day[]|undefined]; changed:[] }>()
const importing=ref(false)
const preview=ref<Day[]>()
const loading=ref(false)
async function load(){
  if(!props.product)return
  loading.value=true
  try{
    preview.value=await get<Day[]>(`${planningUrl}/schedule`,{
      productId:props.product.productId,sourceId:props.source.id,targetId:props.target.id
    })
  }catch{ElMessage.warning('收发计划暂时不可用，手填数据保留')}
  finally{loading.value=false}
}
function merge(add:boolean){
  const values=add ? preview.value : props.schedule
  if(!values)return
  if(props.days.some((d,i)=>fields.some(k=>!Number.isInteger(d[k]) || d[k]+(add?1:-1)*values[i][k]>2147483647))) {
    return ElMessage.warning('请核对输入和合并后的数量上限')
  }
  props.days.forEach((d,i)=>fields.forEach(k=>d[k]=Math.max(0,d[k]+(add?1:-1)*values[i][k])))
  emit('update:schedule',add?values:undefined)
  preview.value=undefined
  emit('changed')
}
function apply(values:number[],origin:Origin){
  values.forEach((n,i)=>props.days[i].targetDemand=n+(props.schedule?.[i].targetDemand||0))
  emit('update:origin',origin)
  importing.value=false
  emit('changed')
}
</script>
<template>
  <div class="ch-heading week-actions">
    <el-button link type="primary" :disabled="disabled" @click="importing=true">导入订单需求</el-button>
    <el-button v-if="schedule" link type="primary" :disabled="disabled" @click="merge(false)">移除已审收发</el-button>
    <el-button v-else link type="primary" :loading="loading" :disabled="disabled||historical" @click="load">合并已审收发</el-button>
  </div>
  <p v-if="origin || schedule" class="ch-muted">{{ sourceLabel(origin) }}{{schedule?' · 已合并采销剩余量':''}}
    <el-button v-if="origin" link type="primary" :disabled="disabled" @click="emit('update:origin',undefined); emit('changed')">保留数值转手填</el-button>
  </p>
  <table class="ch-table ch-inputs">
    <thead><tr><th>日期</th><th colspan="2">{{ source.warehouseName }}</th><th colspan="2">{{ target.warehouseName }}</th></tr>
      <tr><th></th><th>到货</th><th>需求</th><th>到货</th><th>需求</th></tr></thead>
    <tbody><tr v-for="(day,index) in days" :key="index">
      <th>D{{index+1}}</th>
      <td v-for="(key,k) in fields" :key="key">
        <input type="number" min="0" :disabled="disabled" v-model.number="day[key]" @input="emit('changed')"
          :aria-label="`第${index+1}天${k<2?source.warehouseName:target.warehouseName}${k%2?'需求':'到货'}`" />
      </td>
    </tr></tbody>
  </table>
  <el-drawer v-model="importing" title="订单需求与回测" size="min(600px,100%)" destroy-on-close append-to-body>
    <DemandPanel :product="product" :target="target" :days="days" :historical="historical" @apply="apply"/>
  </el-drawer>
  <el-dialog :model-value="!!preview" @close="preview=undefined" title="未来七天已审收发" width="min(540px,95%)" append-to-body>
    <p>只加入尚未履约的数量。若销售单已包含在需求中，请取消并手动核对。</p>
    <table class="ch-table">
      <thead><tr><th>日期</th><th v-for="(field,k) in fields" :key="field">{{ k<2?source.warehouseName:target.warehouseName }}{{ k%2?'销售':'采购' }}</th></tr></thead>
      <tbody><tr v-for="(day,i) in preview" :key="i"><th>D{{i+1}}</th><td v-for="field in fields" :key="field">{{ day[field] }}</td></tr></tbody>
    </table>
    <template #footer>
      <el-button @click="preview=undefined">取消</el-button>
      <el-button type="primary" :disabled="!preview?.some(d=>fields.some(f=>d[f]))" @click="merge(true)">加入当前输入</el-button>
    </template>
  </el-dialog>
</template>
<style scoped>
.week-actions { margin:6px 0 12px; gap:4px }
.week-actions .el-button { margin:0 }
</style>
