<script setup lang="ts">
import { computed, nextTick, onActivated, onDeactivated, ref } from 'vue'
import { useRouter } from 'vue-router'
import { can } from '@/utils/permission'
import {validPage} from '@/utils/paging'
import { get, type Warehouse } from '@/api/chronos'
import { money } from '@/api/trade'
import { queues, type Queue, type Task } from './workbench/queues'
import StockDetails from './workbench/StockDetails.vue'
import ActivityChart from './workbench/ActivityChart.vue'
import './workbench/desk.css'

const router=useRouter()
const tabs=computed(queues)
const key=ref('')
const active=computed(()=>tabs.value.find(q=>q.key===key.value)??tabs.value[0])
const warehouse=ref<number>(),warehouses=ref<Warehouse[]>([])
const counts=ref<Record<string,number|string>>({})
const today=ref(''),keyword=ref(''),page=ref(1),total=ref(0)
const rows=ref<Task[]>([]),selected=ref<Task>(),detail=ref(false)
const loading=ref(false),failed=ref(false),partial=ref(false)
const alerts=computed(()=>active.value?.key==='alerts')
const mobile=window.matchMedia('(max-width: 1000px)')
const rowButtons=ref<HTMLButtonElement[]>([])
let scroll=0,request=0,summary=0,debounce:number
async function select(row:Task){
  selected.value=row
  if(!mobile.matches)return
  scroll=window.scrollY
  detail.value=true
  await nextTick()
  document.querySelector<HTMLButtonElement>('.desk .back')?.focus()
  window.scrollTo(0,0)
}
async function back(){
  if(!detail.value)return
  detail.value=false
  await nextTick()
  rowButtons.value.find(b=>b.getAttribute('aria-pressed')==='true')?.focus({preventScroll:true})
  window.scrollTo(0,scroll)
}
function move(event:KeyboardEvent,index:number){
  const target=(event.currentTarget as HTMLElement).parentElement?.querySelectorAll('button')[index]
  target?.focus()
  if(target && !mobile.matches)selected.value=rows.value[index]
}
function search(){
  window.clearTimeout(debounce)
  debounce=window.setTimeout(()=>load(1),250)
}
async function load(current=1){
  window.clearTimeout(debounce)
  const q=active.value
  if(!q)return
  const seq=++request
  loading.value=true
  failed.value=false
  try{
    const result=await q.load({current,size:q.size,keyword:keyword.value.trim(),targetId:alerts.value?warehouse.value:undefined})
    if(seq!==request)return
    if(!result.records.length&&current>1)return load(validPage(current-1,result.total,q.size))
    rows.value=result.records
    page.value=current
    total.value=result.total
    if(q.key==='trend')counts.value.trend=rows.value[0]?.info?.七日净销售??'—'
    if(!keyword.value && !q.amount)counts.value[q.key]=result.total
    selected.value=rows.value.find(r=>r.id===selected.value?.id)??rows.value[0]
    if(!selected.value)detail.value=false
  }catch{
    if(seq===request){failed.value=true;rows.value=[];selected.value=undefined;detail.value=false}
  }finally{if(seq===request)loading.value=false}
}
function switchTo(q:Queue){
  key.value=q.key
  detail.value=false
  selected.value=undefined
  keyword.value=''
  rows.value=[]
  load()
}
async function refresh(){
  today.value=new Intl.DateTimeFormat('zh-CN',{month:'long',day:'numeric',weekday:'short'}).format(new Date()).replace('周',' · 周')
  if(!key.value)key.value=tabs.value[0]?.key==='trend'?'trend':tabs.value.find(q=>q.key==='alerts')?.key||tabs.value[0]?.key
  const seq=++summary
  partial.value=false
  counts.value={}
  const tasks:Promise<void>[]=[load(page.value)]
  const wanted=(...keys:string[])=>tabs.value.some(q=>keys.includes(q.key))
  if(wanted('alerts'))tasks.push(get<Warehouse[]>('/erp/inventory/warehouses').then(list=>{if(seq===summary)warehouses.value=list}))
  const tradeMetrics=['receivable','payable','overdue','purchaseReview','salesReview','requests','purchaseOpen','salesOpen']
  const mallMetrics=['pendingShipment','pendingReturn','pendingReview']
  if(wanted(...tradeMetrics))tasks.push(get<Record<string,number>>('/erp/trade/summary').then(s=>{
    if(seq!==summary)return
    for(const k of tradeMetrics)if(s[k]!=null)counts.value[k]=['receivable','payable'].includes(k)?money(s[k]):s[k]
  }))
  if(wanted(...mallMetrics))tasks.push(get<Record<string,number>>('/mall/admin/summary').then(s=>{
    if(seq===summary)Object.assign(counts.value,s)
  }))
  for(const q of tabs.value){
    if(tradeMetrics.includes(q.key)||mallMetrics.includes(q.key))continue
    if(q.key==='trend'&&q!==active.value){
      tasks.push(get<{sales:number}[]>('/erp/workbench/activity').then(rows=>{
        if(seq===summary)counts.value.trend=money(rows.reduce((sum,r)=>sum+Number(r.sales),0))
      }))
    }else if(!q.amount && (q!==active.value||keyword.value)){
      const targetId=q.key==='alerts'?warehouse.value:undefined
      tasks.push(q.load({current:1,size:1,keyword:'',targetId}).then(result=>{
        if(seq===summary && (q.key!=='alerts'||targetId===warehouse.value))counts.value[q.key]=result.total
      }))
    }
  }
  const results=await Promise.allSettled(tasks)
  if(seq===summary)partial.value=results.some(r=>r.status==='rejected')
}
onActivated(()=>{refresh();window.addEventListener('focus',refresh)})
onDeactivated(()=>{summary++;request++;window.clearTimeout(debounce);window.removeEventListener('focus',refresh)})
</script>

<template>
  <section class="desk" data-testid="workbench" :class="{drill:detail}" @keydown.esc="back">
    <header class="desk-head">
      <h2>我的工作台</h2><time>{{ today }}</time>
      <el-select v-if="alerts" v-model="warehouse" clearable placeholder="全部仓库" aria-label="预警仓库" @change="load(1)">
        <el-option v-for="w in warehouses" :key="w.id" :label="w.warehouseName" :value="w.id"/>
      </el-select>
      <el-button v-if="can('erp:inventory:adjust')" type="primary" @click="router.push({path:'/erp/inventory',query:{new:'in',warehouse}})">＋　新建入库</el-button>
      <el-button v-else-if="can('report:center:view')" @click="router.push('/report/center')">报表中心</el-button>
      <el-button v-else-if="can('mall:operations:view')" @click="router.push('/mall/operations?tab=analytics')">经营分析</el-button>
      <el-button v-else-if="can('workflow:approval:use')" @click="router.push('/workflow/admin')">流程审批</el-button>
      <el-button v-else @click="refresh">刷新</el-button>
    </header>
    <div v-if="partial" role="alert" class="muted">部分指标暂不可用　<el-button type="primary" link @click="refresh">重试</el-button></div>
    <nav aria-label="我的任务" class="desk-tabs">
      <button v-for="q in tabs" :key="q.key" :aria-pressed="active===q" @click="switchTo(q)">
        {{q.title}}<strong :class="{amount:q.amount}">{{counts[q.key]??'—'}}</strong>
      </button>
    </nav>
    <div v-if="active" class="desk-body" :class="{stocklist:alerts}">
      <section class="task-list">
        <div class="list-heading">
          <div><h3>{{active.title}}</h3><small>{{active.hint}}</small></div>
          <el-input v-if="active.placeholder" v-model="keyword" :placeholder="active.placeholder" maxlength="100" clearable
            @input="search" @keyup.enter="load(1)"/>
        </div>
        <div v-loading="loading" class="task-rows">
          <div class="task-grid labels" :class="{five:active.columns.length===5,three:active.columns.length===3}">
            <span v-for="c in active.columns" :key="c">{{c}}</span>
          </div>
          <el-result v-if="failed" title="任务暂时不可用"><template #extra><el-button @click="load(page)">重新加载</el-button></template></el-result>
          <el-empty v-else-if="!rows.length&&!loading" :image-size="75" :description="keyword?'未找到匹配记录':`暂无${active.title}`"/>
          <button v-for="(r,i) in rows" :key="r.id" ref="rowButtons" class="task-grid" :aria-pressed="r.id===selected?.id"
            :class="{five:r.values.length===4,three:r.values.length===2}" @click="select(r)"
            @keydown.down.prevent="move($event,i+1)" @keydown.up.prevent="move($event,i-1)">
            <span><b>{{r.title}}</b><small v-if="r.code">{{r.code}}</small></span>
            <span v-for="(v,j) in r.values" :key="j" :data-label="active.columns[j+1]"
              :class="{'status-chip':alerts&&j===3,low:r.alert?.level==='LOW',zero:r.alert?.available===0}">{{v}}</span>
          </button>
        </div>
        <footer v-if="!failed">
          共 {{total}} {{alerts?'个仓位':'条'}}
          <el-pagination size="small" hide-on-single-page layout="prev,pager,next" :current-page="page" :page-size="active.size"
            :total="total" :pager-count="5" @current-change="load"/>
          <router-link :to="active.url">{{alerts?'查看全部库存':'查看全部'}} →</router-link>
        </footer>
      </section>
      <article data-testid="task-detail" class="task-detail">
        <button class="back" @click="back">← 返回{{active.title}}</button>
        <StockDetails v-if="selected?.alert" :item="selected.alert"/>
        <template v-else-if="selected">
          <div class="item-head"><div><h3>{{selected.title}}</h3><small>{{selected.code}}</small></div></div>
          <ActivityChart v-if="selected.trend" :rows="selected.trend" :day="selected.id"/>
          <dl><template v-for="(val,label) in selected.info" :key="label"><dt>{{label}}</dt><dd>{{val === '' || val == null ? '—' : val}}</dd></template></dl>
          <div class="actions"><el-button v-if="selected.url" type="primary" @click="router.push(selected.url)">{{selected.action}}</el-button></div>
        </template>
        <p v-else-if="!loading" class="muted">选择任务后，可在这里查看详情。</p>
      </article>
    </div>
    <el-empty v-else description="请从导航菜单选择业务"/>
  </section>
</template>
