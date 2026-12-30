<script setup lang="ts">
import { ref, onBeforeMount } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Operation } from '@element-plus/icons-vue'

const props=defineProps<{columns:{key:string;label:string}[]; filters:Record<string,unknown>}>()
const hidden=defineModel<string[]>('hidden',{required:true})
const emit=defineEmits<{apply:[Record<string,unknown>]}>()
const route=useRoute()
const key=`chronos:view:${route.meta.userId ?? 'local'}:${route.path}`
const saved=ref<Record<string,unknown>>()
const valid=(fields:string[])=>fields.filter(field=>props.columns.some(c=>c.key===field))
onBeforeMount(()=>{
  try{
    const data=JSON.parse(localStorage.getItem(key)||'{}')
    if(Array.isArray(data.hidden))hidden.value=valid(data.hidden).slice(0,props.columns.length-1)
    if(data.filters && typeof data.filters==='object')saved.value=data.filters
  }catch{ /* Storage may be unavailable in a private window. */ }
})
function persist(save=false){
  try{
    localStorage.setItem(key,JSON.stringify({hidden:hidden.value,filters:saved.value}))
    if(save)ElMessage.success('已保存当前筛选')
  }catch{ElMessage.warning('当前浏览器无法保存视图')}
}
function save(){
  saved.value={...props.filters}
  persist(true)
}
function toggle(field:string, visible:unknown){
  hidden.value=visible ? hidden.value.filter(k=>k!==field) : [...hidden.value,field]
  persist()
}
function restore(){
  hidden.value=[]
  saved.value=undefined
  persist()
  emit('apply',{})
}
</script>
<template>
  <el-popover trigger="click" width="265" placement="bottom-end" :teleported="true">
    <template #reference><el-button :icon="Operation">视图</el-button></template>
    <strong>显示列</strong>
    <div class="columns">
      <el-checkbox v-for="c in columns" :key="c.key" :model-value="!hidden.includes(c.key)"
        :disabled="hidden.length>=columns.length-1 && !hidden.includes(c.key)"
        @change="toggle(c.key,$event)">{{c.label}}</el-checkbox>
    </div>
    <div class="muted">点击表头可对本页排序</div>
    <div class="saved">
      <el-button size="small" @click="save">保存筛选</el-button>
      <el-button size="small" :disabled="!saved" @click="emit('apply',{...saved})">应用筛选</el-button>
      <el-button type="primary" link @click="restore">还原</el-button>
    </div>
  </el-popover>
</template>
<style scoped>
.columns{display:grid;grid-template-columns:1fr 1fr;gap:0 8px;margin:10px 0}
.columns .el-checkbox{margin:0}
.saved{border-top:1px solid var(--line);padding-top:12px;margin-top:12px;display:flex}
</style>
