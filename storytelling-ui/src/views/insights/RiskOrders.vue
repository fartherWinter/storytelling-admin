<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { can } from '@/utils/permission'
import { get } from '@/api/chronos'
import { readError } from '@/utils/feedback'
import { compareRisks, verifyGaps, type Gap, type ScenarioName, type Result } from './projection'

const props = defineProps<{ base:Result; stress?:Result; id?:string; selection?:{scenario:ScenarioName;day:number} }>()
defineEmits<{review:[document:string]}>()
const keyword = ref(''), status = ref('')
type Evidence={result:Result;rows:Gap[]}
const verified=ref<Partial<Record<ScenarioName,Evidence>>>({})
const focus=ref<{day?:number;document?:string;scenario?:ScenarioName}>()
const error=ref(''),loading=ref(false),page=ref(1)
let version=0
const orders = computed(() => compareRisks(verified.value.baseline?.result??props.base,verified.value.stress?.result??props.stress))
const groups = computed(() => [...new Set(orders.value.map(o => o.status))])
const filtered = computed(() => orders.value.filter(o =>
  (!status.value || o.status === status.value) && o.code.toLowerCase().includes(keyword.value.toLowerCase())))
const incomplete=computed(()=>props.base.delayed>props.base.risks.length&&!verified.value.baseline||
  props.stress&&props.stress.delayed>props.stress.risks.length&&!verified.value.stress)
const scenarios:ScenarioName[]=['baseline','stress']
const facts=computed(()=>scenarios.flatMap(scenario=>
  (verified.value[scenario]?.rows??[]).filter(row=>focus.value?.document?row.document===focus.value.document:
    scenario===focus.value?.scenario&&row.day===focus.value.day).map(row=>({...row,scenario}))))
async function load(){
  const current=++version
  loading.value=true;error.value=''
  try{
    for(const scenario of scenarios){
      const result=scenario==='baseline'?props.base:props.stress
      if(!result||verified.value[scenario])continue
      const url=props.id?`/erp/scenarios/business/${props.id}/shortages`:'/erp/insights/shortages'
      const rows:Gap[]=[]
      for(let p=1;;p++){
        const batch=await get<{total:number;rows:Gap[]}>(url,{scenario,horizon:result.days.length,page:p,size:100},true)
        if(current!==version)return
        rows.push(...batch.rows)
        if(rows.length>=batch.total||!batch.rows.length)break
      }
      const complete=verifyGaps(result,rows)
      if(!complete){error.value='明细和汇总不一致，风险待核实。请刷新推演后重试。';return}
      verified.value[scenario]={rows,result:complete}
    }
  }catch(e){if(current===version)error.value=readError(e)}
  finally{if(current===version)loading.value=false}
}
function inspect(filter:NonNullable<typeof focus.value>){
  focus.value=filter;page.value=1
  if(!loading.value)load()
}
watch(()=>props.selection,s=>{if(s)inspect(s)})
watch(()=>props.base,()=>{
  version++;verified.value={};error.value='';loading.value=false
  if(focus.value||incomplete.value)load()
},{immediate:true})
</script>

<template>
  <div v-if="error" role="alert">{{error}} <el-button @click="load">重试</el-button></div>
  <section v-if="focus" class="evidence" v-loading="loading">
    <div class="toolbar">
      <b>{{focus.day?`第 ${focus.day} 天 · ${focus.scenario==='stress'?'压力情景':'基线'}`:'原单分配'}} · 缺料明细</b>
      <el-button link type="primary" @click="focus=undefined">收起明细</el-button>
    </div>
    <p class="muted">{{id?'按快照时点还原':'当前基线'}}。可用为该行分配前余额，分配含本行预留。销售缺成品与工单缺原料分开处理，不叠加为采购量。</p>
    <article v-for="r in facts.slice((page-1)*10,page*10)" :key="r.scenario+r.document+r.key">
      <b>{{r.scenario==='stress'?'压力情景':'基线'}} · {{r.date}} · {{r.kind==='SALE'?'销售缺成品':'工单缺原料'}} · 缺 {{r.shortage}} 件</b>
      <div>{{r.document}} · 交期 {{r.due}}</div>
      <div v-if="r.source">{{r.source.warehouse}} · {{r.source.code}} · {{r.source.product}} <span v-if="r.kind==='NEED'">· 已领 {{r.source.issued}}</span></div>
      <div v-else>商品与仓库键 {{r.key}} · 名称及关联单：历史快照未记录</div>
      <div>需求 {{r.required}} · 可用 {{r.available}} · 预留 {{r.held}} · 分配 {{r.allocated}} · 缺口 {{r.shortage}}</div>
      <div v-for="a in r.arrivals" :key="a.document">预计到货 {{a.date}} · {{a.document}} · {{a.quantity}} 件</div>
      <div v-if="!r.arrivals.length">无已确认的采购到货</div>
      <div v-if="r.source?.purchase||r.source?.child">已关联 {{r.source.purchase?'采购需求':'子计划'}} {{r.source.purchase||r.source.child}}</div>
      <router-link v-if="r.kind==='NEED'&&can('erp:mfg:plan')" :to="{path:'/mfg/plans',query:{keyword:r.document,from:'risk'}}">查看当前计划，复核净缺口</router-link>
      <router-link v-else-if="r.kind==='SALE'&&can('erp:sales:list')" :to="{path:'/trade/sales',query:{keyword:r.document,from:'risk'}}">查看当前销售单，核对交期</router-link>
      <span v-else>无原单查看权限</span>
      <el-button v-if="id&&can(r.kind==='SALE'?'erp:sales:list':'erp:mfg:plan')" link type="primary" @click="$emit('review',r.document)">查看履约复盘</el-button>
    </article>
    <el-pagination v-if="facts.length>10" v-model:current-page="page" :page-size="10" :total="facts.length" layout="prev,pager,next" :pager-count="5"/>
  </section>
  <div class="toolbar">
    <el-input v-model.trim="keyword" clearable placeholder="搜索风险单号" aria-label="搜索风险单号" style="width:min(100%,300px)"/>
    <el-select v-if="stress" v-model="status" aria-label="情景归属" placeholder="全部情景" style="width:155px">
      <el-option value="" label="全部情景"/>
      <el-option v-for="g in groups" :key="g" :label="g" :value="g"/>
    </el-select>
    <span class="muted">匹配 {{ filtered.length }} 单 · 基线 {{ base.delayed }} 单<span v-if="stress"> / 压力 {{ stress.delayed }} 单</span></span>
  </div>
  <p v-if="incomplete" class="notice">
    每个情景最多列出 100 个单号。清单不全时，未列出的单据是否有风险仍待核实。
  </p>
  <el-table :data="filtered" max-height="450" :empty-text="orders.length ? '没有匹配的单据' : '当前没有预计缺料的工单或销售单'">
    <el-table-column label="风险单号" min-width="166">
      <template #default="{row}">
        <div class="risk-order">
          <router-link v-if="row.sale && can('erp:sales:list')" :to="{path:'/trade/sales',query:{keyword:row.code,from:'risk'}}">{{ row.code }}</router-link>
          <router-link v-else-if="!row.sale && can('erp:mfg:plan')" :to="{path:'/mfg/plans',query:{keyword:row.code,from:'risk'}}">{{ row.code }}</router-link>
          <span v-else>{{ row.code }} · 无原单查看权限</span>
          <el-button link type="primary" @click="inspect({document:row.code})">明细</el-button>
        </div>
      </template>
    </el-table-column>
    <el-table-column label="单据" width="70"><template #default="{row}">{{ row.sale ? '销售单' : '工单' }}</template></el-table-column>
    <el-table-column v-if="stress" prop="status" label="情景归属" width="112"/>
  </el-table>
  <p class="muted">单号按情景去重。点击可查有权限的当前单据，单据状态可能已发生变化。</p>
</template>

<style scoped>
a{color:var(--brand);overflow-wrap:anywhere}.notice{color:var(--el-color-warning)}
.risk-order{display:flex;align-items:center;flex-wrap:wrap;column-gap:16px;overflow-wrap:anywhere}
.risk-order .el-button{min-height:36px}
.evidence{overflow-wrap:anywhere;line-height:1.75;margin:12px 0}.evidence article{border-top:1px solid var(--line);padding:12px 0}
.evidence article a{display:inline-block;margin:6px 18px 6px 0}.evidence article .el-button{min-height:36px}
</style>
