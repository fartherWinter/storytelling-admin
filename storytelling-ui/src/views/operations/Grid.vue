<script setup lang="ts">
import {ref,computed,watch,onMounted,onBeforeUnmount} from 'vue'
import {cash,labels,short,type Row} from '@/api/operations'
import {validPage} from '@/utils/paging'
const p=defineProps<{rows:Row[],cols:Record<string,string>,width?:number,empty?:string,compact?:boolean,remote?:boolean}>()
const page=ref(1)
const view=computed(()=>p.remote?p.rows:p.rows.slice((page.value-1)*15,page.value*15))
const full=ref('')
const expanded=ref('')
const narrow=window.matchMedia('(max-width:640px)')
const mobile=ref(narrow.matches)
function resize(){mobile.value=narrow.matches}
onMounted(()=>narrow.addEventListener('change',resize))
onBeforeUnmount(()=>narrow.removeEventListener('change',resize))
watch(()=>p.rows,rows=>{full.value='';expanded.value='';page.value=validPage(page.value,rows.length,15)})
const identifiers=['id','job_id','project_id','parent_id','purchase_id','child_id']
const currency=['rate','budget','material','amount','expenses','margin','revenue','labor','advance','balance','cost','price','parts_cost']
function display(key:string,r:Row){
  const v=r[key]
  if(v==null||v==='')return '—'
  if(currency.includes(key))return '¥'+cash(v)
  if(identifiers.includes(key))return short(String(v))
  if(['kind','mode','action'].includes(key))return labels[v]??v
  if(typeof v==='string'&&/^\d{4}-\d\d-\d\d[T ]\d\d:\d\d/.test(v))return v.slice(0,16).replace('T',' ')
  return v
}
</script>
<template>
  <section v-if="mobile&&(remote||compact)" class="small-orders">
    <p v-if="!view.length" class="muted">{{empty||'暂无记录'}}</p>
    <article v-for="(row,index) in view" :key="row.id||index">
      <dl>
        <template v-for="(title,key) in cols" :key="key">
          <dt>{{title}}</dt>
          <dd>
            <button v-if="identifiers.includes(String(key))&&row[key]" type="button" class="full-id" :aria-expanded="full===row[key]" @click="full=full===row[key]?'':row[key]">{{display(String(key),row)}}</button>
            <span v-else>{{key==='state'?labels[row.state]:display(String(key),row)}}</span>
            <div v-if="full&&full===row[key]">{{full}}</div>
          </dd>
        </template>
      </dl>
      <div class="line">
        <el-button v-if="$slots.detail" :aria-expanded="expanded===row.id" @click="expanded=expanded===row.id?'':row.id">{{expanded===row.id?'收起明细':'查看明细'}}</el-button>
        <slot name="actions" :row="row"/>
      </div>
      <slot v-if="expanded===row.id" name="detail" :row="row"/>
    </article>
  </section>
  <el-table v-else :data="view" :empty-text="empty||'暂无记录'" :size="compact?'small':'default'">
    <el-table-column v-if="$slots.detail" type="expand" width="42"><template #default="{row}"><div class="detail"><slot name="detail" :row="row"/></div></template></el-table-column>
    <el-table-column v-for="(title,key) in cols" :key="key" :label="title" :min-width="Math.max(104,title.length*16+28,['title','name','product_name','created_at','started','ended','reason','note','business_no'].includes(String(key))?155:0)" :align="currency.includes(String(key))?'right':'left'" show-overflow-tooltip>
      <template #default="{row}">
        <span v-if="key==='state'" class="status-chip" :data-state="row.state">{{labels[row.state]||row.state}}</span>
        <button v-else-if="identifiers.includes(String(key))&&row[key]" type="button" class="full-id" :title="row[key]" :aria-expanded="full===row[key]" @click="full=full===row[key]?'':row[key]">{{display(String(key),row)}}</button>
        <span v-else>{{display(String(key),row)}}</span>
      </template>
    </el-table-column>
    <el-table-column v-if="$slots.actions" label="操作" :width="width||150" fixed="right"><template #default="{row}"><slot name="actions" :row="row"/></template></el-table-column>
  </el-table>
  <p v-if="full&&!(mobile&&(remote||compact))" class="full-key" @keydown.esc="full=''"><span>{{full}}</span> <el-button link @click="full=''">收起</el-button></p>
  <el-pagination v-if="!remote&&rows.length>15" v-model:current-page="page" :page-size="15" :total="rows.length" layout="prev,pager,next" :pager-count="5"/>
</template>
<style scoped>
.full-id{color:var(--brand);font:inherit;border:0;padding:5px 0;background:none;cursor:pointer}
.full-key{overflow-wrap:anywhere;user-select:all}
.small-orders article{border-top:1px solid var(--line);padding:12px 0}
.small-orders dl{display:grid;grid-template-columns:6em minmax(0,1fr);gap:4px 10px;line-height:1.6;margin:0 0 8px}
.small-orders dt{color:var(--slate)}.small-orders dd{margin:0;overflow-wrap:anywhere}
.small-orders .line{margin-bottom:10px}.small-orders :deep(.el-button),.small-orders .full-id{min-height:36px;min-width:40px}
</style>
