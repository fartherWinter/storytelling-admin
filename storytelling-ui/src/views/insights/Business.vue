<template>
 <main class="page" v-loading="busy">
  <header class="page-header"><h2>经营推演</h2><el-button type="primary" @click="dialog=true">新建推演</el-button></header>
  <div class="toolbar"><el-select v-model="selected" placeholder="当前经营基线 · 30 天" style="width:min(100%,350px)" clearable @change="load"><el-option v-for="s in history" :key="s.id" :value="s.id" :label="`${s.name} · ${s.horizon} 天`"/></el-select><el-button @click="load">刷新</el-button><el-button v-if="selected" @click="replay">按快照重算</el-button></div>
  <p class="muted" v-if="detail">快照 {{detail.cutoff}} · {{fields.map(f=>f.title+' '+detail!.parameters[f.key]+f.unit).join('，')}}</p>
  <section v-if="base" class="metrics"><div v-for="m in metrics" :key="m.key">{{m.name}}<strong>{{fmt(base[m.key])}}</strong><span v-if="stress">压力情景 {{fmt(stress[m.key])}}</span></div></section>
  <p class="muted">按仓计算，金额单位为元。应收应付按到期日收付，未履约销售按可交付量预计；毛利按结存均价或商品采购价估算。未开账时只预测净收支。</p>
  <p v-if="review" class="review">第 {{review.day}} 天复盘{{review.partial?'（当日未结束）':''}}：累计实际净发货额 {{fmt(review.revenue)}}，现金余额 {{fmt(review.cash)}}，同期基线 {{fmt(review.expected.cash)}}。</p>
  <el-tabs v-if="base"><el-tab-pane label="逐日预测"><el-table :data="base.days" max-height="540"><el-table-column label="天数" prop="day" width="68"/>
   <el-table-column v-for="m in columns" :key="m.key" :label="m.name" min-width="145" align="right"><template #default="{row,$index}">{{fmt(row[m.key])}}<span v-if="stress" class="contrast">{{fmt(stress.days[$index][m.key])}}</span></template></el-table-column></el-table>
   <p v-if="stress" class="muted">上行是基线，下行蓝字为压力情景。</p></el-tab-pane>
   <el-tab-pane label="缺料与延期"><section class="risks"><div v-for="(r,i) in stress?[base,stress]:[base]" :key="i"><h3>{{i?'压力情景':'基线'}} · {{r.delayed}} 单</h3><p v-if="!r.risks.length" class="muted">当前没有预计缺料的工单或销售订单。</p><p v-for="no in r.risks" :key="no">{{no}}</p></div></section></el-tab-pane>
  </el-tabs>
  <el-dialog v-model="dialog" title="新建经营推演" width="530px"><el-form label-position="left" label-width="130px">
   <el-form-item label="名称"><el-input v-model.trim="name" maxlength="80" placeholder="例如：旺季备货"/></el-form-item>
   <el-form-item label="推演周期"><el-radio-group v-model="horizon"><el-radio-button v-for="d in [7,30,90]" :key="d" :value="d">{{d}} 天</el-radio-button></el-radio-group></el-form-item>
   <el-form-item v-for="f in fields" :key="f.key" :label="f.title+'（'+f.unit+'）'"><el-input-number v-model="params[f.key]" :min="f.min" :max="f.max" :precision="0"/></el-form-item>
  </el-form><template #footer><el-button @click="dialog=false">取消</el-button><el-button type="primary" :loading="busy" :disabled="!name" @click="create">保存快照并对比</el-button></template></el-dialog>
 </main>
</template>
<script setup lang="ts">
import {ref,onActivated} from 'vue'
import {get,post} from '@/api/chronos'
import {ElMessage} from 'element-plus'
type Day=Record<string,number|null>
type Result={minimum:number|null;gap:number|null;shortage:number;delayed:number;margin:number;risks:string[];days:Day[]}
type Pair={baseline:Result;stress:Result}
type Scenario={id:string;name:string;horizon:number;cutoff:string;parameters:Record<string,number>;result:Pair}
const fields=[{key:'demandPct',title:'销售需求变化',unit:'%',min:-100,max:300},{key:'pricePct',title:'采购价格变化',unit:'%',min:-100,max:300},{key:'supplyDays',title:'采购延迟',unit:'天',min:0,max:90},{key:'rejectPct',title:'生产不良率',unit:'%',min:0,max:100},{key:'collectionDays',title:'回款延迟',unit:'天',min:0,max:90}]
const metrics=[{key:'minimum',name:'最低现金余额'},{key:'gap',name:'资金缺口'},{key:'shortage',name:'累计缺料量'},{key:'delayed',name:'延期单数'},{key:'margin',name:'预计毛利'}] as const
const columns=[{key:'net',name:'当日净收支'},{key:'cash',name:'日末现金余额'},{key:'shortage',name:'累计缺料量'},{key:'margin',name:'累计毛利'}]
const params=ref<Record<string,number>>({demandPct:20,pricePct:10,supplyDays:2,rejectPct:5,collectionDays:7})
const url='/erp/scenarios/business',history=ref<Scenario[]>([]),selected=ref(''),detail=ref<Scenario>(),base=ref<Result>(),stress=ref<Result>(),review=ref<{day:number;partial:boolean;cash:number;revenue:number;expected:Day}>()
const busy=ref(false),dialog=ref(false),name=ref(''),horizon=ref(30)
function fmt(n?:number|null){return n==null?'未开账':Number(n).toLocaleString('zh-CN',{maximumFractionDigits:2})}
async function load(){
 busy.value=true
 try{
  history.value=await get(url);detail.value=undefined;stress.value=undefined;review.value=undefined
  if(!selected.value){base.value=await get('/erp/insights/overview');return}
  const path=`${url}/${selected.value}`;const row=await get<Scenario>(path+'/compare');detail.value=row;base.value=row.result.baseline;stress.value=row.result.stress;review.value=await get(path+'/review')
 }finally{busy.value=false}
}
async function create(){busy.value=true;try{selected.value=await post(url,{id:crypto.randomUUID(),name:name.value,horizon:horizon.value,parameters:params.value});dialog.value=false;await load()}finally{busy.value=false}}
async function replay(){const r=await post<Pair>(`${url}/${selected.value}/run`);base.value=r.baseline;stress.value=r.stress;ElMessage.success('已按保存时的数据重算')}
onActivated(load)
</script>
<style scoped>
.metrics,.risks{display:flex;flex-wrap:wrap;gap:16px 40px}.metrics span,.contrast{display:block;color:var(--brand);font-size:13px;margin-top:4px}.review{padding:12px 16px;background:var(--tint);border-radius:8px;line-height:1.8}.muted,.risks{line-height:1.75;overflow-wrap:anywhere}.risks div{min-width:0}
</style>
