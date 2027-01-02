<template>
 <main class="page" v-loading="loading">
  <header class="page-header"><h2>单据与消息</h2><el-button @click="load">刷新</el-button></header>
  <div v-if="error" role="alert"><span>{{error}}</span> <el-button @click="load">重试</el-button></div>
  <section class="counts"><button v-for="(n,key) in queues" :key="key" @click="jump(String(key))">{{ labels[key]?.[0] }}<strong>{{ n }}</strong></button></section>
  <div class="toolbar"><router-link v-for="path in allowedFavorites" :key="path" :to="path">{{ title(path) }}</router-link>
   <el-popover trigger="click" :width="260"><template #reference><el-button text type="primary">管理常用菜单</el-button></template>
    <el-scrollbar max-height="320px"><el-checkbox-group v-model="favorites" @change="save"><div v-for="p in available" :key="p"><el-checkbox :value="p">{{ title(p) }}</el-checkbox></div></el-checkbox-group></el-scrollbar>
   </el-popover>
  </div>
  <el-tabs v-model="tab">
   <el-tab-pane label="单据查询" name="orders">
    <form class="toolbar" @submit.prevent="search"><el-input aria-label="搜索单据" v-model.trim="keyword" placeholder="订单号、往来单位、库存业务号或调拨商品" clearable style="width:min(100%,360px)" @clear="search"/><el-checkbox v-model="mine" @change="search">我发起的</el-checkbox><el-button type="primary" native-type="submit">查询</el-button></form>
    <el-table :data="orders" empty-text="没有符合条件的单据"><el-table-column label="单号" min-width="210"><template #default="{row}"><router-link :to="row.path">{{row.code}}</router-link></template></el-table-column>
     <el-table-column prop="title" label="往来单位 / 商品" min-width="150"/><el-table-column label="状态" width="105"><template #default="{row}">{{states[row.state]||row.state}}</template></el-table-column><el-table-column prop="related" label="关联业务号" min-width="200"/><el-table-column label="创建时间" min-width="175"><template #default="{row}">{{time(row.createdAt)}}</template></el-table-column></el-table>
   </el-tab-pane>
   <el-tab-pane label="站内消息" name="alerts"><el-table :data="alerts" empty-text="暂无站内消息"><el-table-column label="消息" min-width="230"><template #default="{row}"><el-button link type="primary" @click="read(row,true)">{{row.title}}</el-button></template></el-table-column><el-table-column label="时间" min-width="180"><template #default="{row}">{{time(row.createdAt)}}</template></el-table-column><el-table-column width="110"><template #default="{row}"><span v-if="row.readAt">已读</span><el-button v-else text @click="read(row,false)">标为已读</el-button></template></el-table-column></el-table></el-tab-pane>
   <el-tab-pane label="我的操作" name="audit"><el-table :data="audit" empty-text="暂无操作记录"><el-table-column prop="action" label="操作路径" min-width="280"/><el-table-column prop="referenceNo" label="关联编号" min-width="160"/><el-table-column label="时间" min-width="180"><template #default="{row}">{{time(row.createdAt)}}</template></el-table-column></el-table></el-tab-pane>
  </el-tabs>
 </main>
</template>
<script setup lang="ts">
import {ref,computed,onActivated} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {get,post,labels as transfer} from '@/api/chronos'
import {can} from '@/utils/permission'
import {readError} from '@/utils/feedback'
import {time} from '@/api/trade'
import {access} from '@/router'
const route=useRoute(),router=useRouter(),tab=ref('orders'),keyword=ref(''),mine=ref(false)
const labels:Record<string,string[]>={unread:['未读消息',''],picking:['待发运','/wms/picking'],quality:['待检验','/qms/inspections'],jobs:['未完工','/mfg/jobs'],repairs:['维修中','/maintenance/devices'],expenses:['待审核费用与工时','/projects/charges'],
  qualityPending:['质量待处理','/qms/inspections'],qualityQuarantine:['质量隔离','/qms/inspections?state=QUARANTINE'],
  costPendingInventory:['库存成本待同步','/accounting/cost'],costPendingCash:['收付来源待同步','/trade/settlements'],
  costPendingJobs:['完工成本待同步','/accounting/cost'],costMismatches:['成本来源异常','/trade/settlements'],
  traceUnresolved:['未闭环追溯','/qms/inspections']}
const states:Record<string,string>={...transfer,APPROVED:'已批准',PARTIAL:'部分履约',CLOSED:'已关闭',COMPLETED:'已完成'}
const queues=ref<Record<string,number>>({}),orders=ref<object[]>([]),audit=ref<object[]>([]),alerts=ref<object[]>([]),favorites=ref<string[]>([])
const available=Object.keys(access).filter(k=>access[k].some(can)&&k!=='/desk/inbox')
const allowedFavorites=computed(()=>favorites.value.filter(p=>available.includes(p)))
const title=(p:string)=>router.resolve(p).meta.title
function jump(k:string){if(k==='unread')tab.value='alerts';else router.push(labels[k][1])}
const error=ref(''),loading=ref(false)
async function save(){
  try{await post('/erp/workbench/favorites',favorites.value)}
  catch{/* 保留本次勾选 */}
}
async function read(row:{id:number;path:string;readAt?:string},open:boolean){
  try{if(!row.readAt)await post(`/erp/notifications/${row.id}/read`)}catch{return}
  if(open)router.push(row.path);else await load()
}
const query=()=>get<object[]>('/erp/search',{keyword:keyword.value,mine:mine.value},true)
async function search(){
  loading.value=true;error.value=''
  try{orders.value=await query()}
  catch(e){error.value=readError(e)}
  finally{loading.value=false}
}
async function load(){
  loading.value=true;error.value=''
  try{
    const [counts,list,log,pins,rows]=await Promise.all([
      get<Record<string,any>>('/erp/workbench/overview',undefined,true),get<object[]>('/erp/notifications',undefined,true),
      get<object[]>('/erp/workbench/audit',undefined,true),get<string[]>('/erp/workbench/favorites',undefined,true),query()])
    const flat:Record<string,number>={...Object.fromEntries(Object.entries(counts).filter(([,v])=>typeof v==='number'))}
    const add=(key:string,value:any)=>{if(value!=null)flat[key]=Number(value)}
    add('qualityPending',counts.qualitySummary?.pending)
    add('qualityQuarantine',counts.qualitySummary?.quarantine)
    add('costPendingInventory',counts.costSummary?.pendingInventory)
    add('costPendingCash',counts.costSummary?.pendingCash)
    add('costPendingJobs',counts.costSummary?.pendingJobs)
    add('costMismatches',counts.costSummary?.mismatches)
    add('traceUnresolved',counts.traceSummary?.unresolved)
    queues.value=flat;alerts.value=list;audit.value=log;favorites.value=pins;orders.value=rows
  }catch(e){error.value=readError(e)}
  finally{loading.value=false}
}
onActivated(()=>{if(route.query.tab==='alerts')tab.value='alerts';load()})
</script>
<style scoped>
.counts{display:flex;flex-wrap:wrap;gap:12px 36px;padding-bottom:22px;border-bottom:1px solid var(--line);margin-bottom:14px}.counts button{border:0;background:transparent;color:var(--slate);cursor:pointer;text-align:left;padding:0}.counts strong{display:block;color:var(--ink);font-size:26px;margin-top:4px}.counts button:hover strong,a{color:var(--brand)}a{text-decoration:none;overflow-wrap:anywhere}a:hover{text-decoration:underline}
</style>
