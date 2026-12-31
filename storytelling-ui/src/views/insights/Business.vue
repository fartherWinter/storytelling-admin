<template>
 <main class="page" v-loading="busy">
  <header class="page-header"><h2>经营推演</h2><el-button type="primary" @click="dialog=true">新建推演</el-button></header>
  <div class="toolbar">
    <el-select v-model="selected" placeholder="当前经营基线" aria-label="经营快照" style="width:min(100%,350px)" clearable @change="load()">
      <el-option value="" label="当前经营基线"/>
      <el-option v-for="s in history" :key="s.id" :value="s.id" :label="`${s.name} · ${s.horizon} 天`"/>
    </el-select>
    <el-radio-group v-if="!selected" v-model="period" aria-label="基线周期" @change="load()">
      <el-radio-button v-for="d in [7,30,90]" :key="d" :value="d">{{d}} 天</el-radio-button>
    </el-radio-group>
    <el-button @click="load()">刷新</el-button>
    <el-button v-if="detail" @click="replay">按快照重算</el-button>
  </div>
  <el-alert v-if="error" :title="error" type="error" :closable="false"/>
  <p class="muted" v-if="detail">快照 {{detail.cutoff.replace('T',' ')}} · {{fields.map(f=>f.title+' '+detail!.parameters[f.key]+f.unit).join('，')}}</p>
  <ForecastPanel v-if="base" :key="detail?.id||base.days.length" :base="base" :stress="stress" :review="review" :id="detail?.id"/>
  <el-dialog v-model="dialog" title="新建经营推演" width="530px" top="4vh"><el-form label-position="left" label-width="130px">
   <el-form-item label="名称"><el-input v-model.trim="name" maxlength="80" placeholder="例如：旺季备货"/></el-form-item>
   <el-form-item label="推演周期"><el-radio-group v-model="horizon"><el-radio-button v-for="d in [7,30,90]" :key="d" :value="d">{{d}} 天</el-radio-button></el-radio-group></el-form-item>
   <el-form-item v-for="f in fields" :key="f.key" :label="f.title+'（'+f.unit+'）'"><el-input-number v-model="params[f.key]" :min="f.min" :max="f.max" :precision="0"/></el-form-item>
  </el-form><template #footer><el-button @click="dialog=false">取消</el-button><el-button type="primary" :loading="busy" :disabled="!name" @click="create">保存快照并对比</el-button></template></el-dialog>
 </main>
</template>
<script setup lang="ts">
import {ref,onActivated} from 'vue'
import {get,post} from '@/api/chronos'
import {readError,requestNumber} from '@/utils/feedback'
import {ElMessage} from 'element-plus'
import ForecastPanel from './ForecastPanel.vue'
import type {Result,Review} from './projection'
type Pair={baseline:Result;stress:Result}
type Summary={id:string;name:string;horizon:number;cutoff:string}
type Scenario=Summary & {parameters:Record<string,number>;result:Pair}
const fields=[{key:'demandPct',title:'销售需求变化',unit:'%',min:-100,max:300},{key:'pricePct',title:'采购价格变化',unit:'%',min:-100,max:300},{key:'supplyDays',title:'采购延迟',unit:'天',min:0,max:90},{key:'rejectPct',title:'生产不良率',unit:'%',min:0,max:100},{key:'collectionDays',title:'回款延迟',unit:'天',min:0,max:90}]
const params=ref<Record<string,number>>({demandPct:20,pricePct:10,supplyDays:2,rejectPct:5,collectionDays:7})
const url='/erp/scenarios/business',history=ref<Summary[]>([]),selected=ref(''),detail=ref<Scenario>()
const base=ref<Result>(),stress=ref<Result>(),review=ref<Review>(),period=ref(30),error=ref('')
const busy=ref(false),dialog=ref(false),name=ref(''),horizon=ref(30)
const request=requestNumber()
async function load(saved=false){
 busy.value=true;error.value=''
 try{
  history.value=await get(url,undefined,true)
  if(!selected.value){
    base.value=await get<Result>('/erp/insights/overview',{horizon:period.value},true)
    detail.value=undefined;stress.value=undefined;review.value=undefined
    return
  }
  const path=`${url}/${selected.value}`
  const [row,actual]=await Promise.all([get<Scenario>(path+'/compare',undefined,true),get<Review>(path+'/review',undefined,true)])
  detail.value=row;base.value=row.result.baseline;stress.value=row.result.stress;review.value=actual
 }catch(e){
  base.value=undefined;detail.value=undefined
  error.value=readError(e,saved)
 }finally{busy.value=false}
}
async function create(){
 if(busy.value)return
 busy.value=true;error.value=''
 try{
  const input={name:name.value,horizon:horizon.value,parameters:params.value}
  selected.value=await post<string>(url,{id:request.for(url,input),...input})
  request.done()
  dialog.value=false
  await load(true)
 }catch{/* 由请求拦截器提示，保留输入与编号。 */}
 finally{busy.value=false}
}
async function replay(){
 busy.value=true;error.value=''
 try{
  const r=await post<Pair>(`${url}/${selected.value}/run`)
  base.value=r.baseline;stress.value=r.stress
  ElMessage.success('已按保存时的数据重算')
 }catch{/* 请求失败时保留上次结果。 */}
 finally{busy.value=false}
}
onActivated(load)
</script>
<style scoped>
.muted{line-height:1.75;overflow-wrap:anywhere}
</style>
