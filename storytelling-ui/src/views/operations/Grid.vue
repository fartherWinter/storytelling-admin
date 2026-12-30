<script setup lang="ts">
import {ref,computed,watch} from 'vue'
import {cash,labels,short,type Row} from '@/api/operations'
const p=defineProps<{rows:Row[],cols:Record<string,string>,width?:number,empty?:string,compact?:boolean}>()
const page=ref(1)
const view=computed(()=>p.rows.slice((page.value-1)*15,page.value*15))
watch(()=>p.rows.length,()=>page.value=1)
const currency=['rate','budget','material','amount','expenses','margin','revenue','labor','advance','balance','cost','price','parts_cost']
function display(key:string,r:Row){
  const v=r[key]
  if(v==null||v==='')return '—'
  if(currency.includes(key))return '¥'+cash(v)
  if(['id','job_id','project_id','parent_id','purchase_id','child_id'].includes(key))return short(String(v))
  if(['kind','mode','action'].includes(key))return labels[v]??v
  if(typeof v==='string'&&/^\d{4}-\d\d-\d\d[T ]\d\d:\d\d/.test(v))return v.slice(0,16).replace('T',' ')
  return v
}
</script>
<template>
  <el-table :data="view" :empty-text="empty||'暂无记录'" :size="compact?'small':'default'">
    <el-table-column v-if="$slots.detail" type="expand" width="42"><template #default="{row}"><div class="detail"><slot name="detail" :row="row"/></div></template></el-table-column>
    <el-table-column v-for="(title,key) in cols" :key="key" :label="title" :min-width="Math.max(104,title.length*16+28,['title','name','product_name','created_at','started','ended','reason','note','business_no'].includes(String(key))?155:0)" :align="currency.includes(String(key))?'right':'left'" show-overflow-tooltip>
      <template #default="{row}"><span v-if="key==='state'" class="status-chip" :data-state="row.state">{{labels[row.state]||row.state}}</span><span v-else>{{display(String(key),row)}}</span></template>
    </el-table-column>
    <el-table-column v-if="$slots.actions" label="操作" :width="width||150" fixed="right"><template #default="{row}"><slot name="actions" :row="row"/></template></el-table-column>
  </el-table>
  <el-pagination v-if="rows.length>15" v-model:current-page="page" :page-size="15" :total="rows.length" layout="prev,pager,next" :pager-count="5"/>
</template>
