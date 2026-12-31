import { computed, onActivated, onDeactivated, onMounted, reactive } from 'vue'
import {useRoute} from 'vue-router'
import {validPage} from '@/utils/paging'
import { ElMessage } from 'element-plus'
import { get, post } from './chronos'
import { readError,requestNumber } from '@/utils/feedback'

// Endpoints return a page-specific set of named tables. IDs remain strings for UUIDs and numbers for ERP keys.
export type Row = Record<string,any>
export type Field = { key:string, label:string, type?:'text'|'integer'|'money'|'date'|'time'|'choice', choices?:Row[], optional?:boolean, initial?:string|number, min?:number }
export const field=(key:string,label:string,type:Field['type']='text',optional=false,initial?:string|number):Field=>({key,label,type,optional,initial})
export const pick=(key:string,label:string,choices:Row[],optional=false):Field=>({key,label,type:'choice',choices,optional})
export const day=()=>new Date(Date.now()-new Date().getTimezoneOffset()*60000).toISOString().slice(0,10)
export const cash=(v:number)=>Number(v||0).toLocaleString('zh-CN',{minimumFractionDigits:2,maximumFractionDigits:2})
export const short=(id:string)=>id?.slice(0,8).toUpperCase()
export const labels:Record<string,string>={
 ACTIVE:'在用',LEFT:'已离职',FUTURE:'待入职',ARCHIVED:'历史版本',PLAN:'计划中',READY:'就绪',RUNNING:'进行中',INSPECT:'待放行',DONE:'已完工',CANCELLED:'已作废',
 PENDING:'待处理',APPROVED:'已批准',REJECTED:'已驳回',SETTLED:'已核销',CLOSED:'已处置',QUARANTINE:'隔离中',DOWN:'停机维修',INCOMING:'来料',PROCESS:'过程',FINAL:'完工',
 TASK:'任务',MILESTONE:'里程碑',RISK:'风险',TIME:'工时',EXPENSE:'费用',BUY:'采购',MAKE:'独立生产',EXPLODE:'展开用料',I:'领料',R:'退料',M:'备件',F:'成品入库',
 HIRE:'入职',TRANSFER:'转岗',LEAVE:'离职',PAID:'已出借',LINKED:'报销中',decide:'放行',rework:'返工复检',scrap:'报废 / 拒收'
}
export type WorkOrder={id:string;product_name:string;product_code:string;state:string;qty:number;stage:number;due:string;gaps?:number}
export type Need={job_id:string;product_id:number;product_code:string;product_name:string;qty:number;issued:number;available:number;inbound:number;prior_need:number;shortage:number;source_bom?:string;purchase_id?:string;child_id?:string}
type JobPage={rows:WorkOrder[];total:number}
export function useOperations(url:string,scope?:'plan'|'shop') {
  const request=requestNumber()
  const route=useRoute()
  let sequence=0,timer:number
  const state=reactive({loading:false,saving:false,error:'',invalid:'',search:'',data:{} as Record<string,Row[]>,
    page:1,total:0,status:'',scope,optionsBusy:false,
    dialog:'',endpoint:'',draft:{} as Row,fields:[] as Field[],hint:'',wide:false})
  const items=(key:string)=>state.data[key]??[]
  const rows=computed(()=>scope?items('rows'):items('rows').filter(row=>!state.search||Object.values(row).some(v=>String(v??'').toLowerCase().includes(state.search.toLowerCase()))))
  async function load(saved=false){
    if(state.loading&&!scope)return
    const current=++sequence
    state.loading=true;state.error=''
    try{
      if(!scope){state.data=await get<Record<string,Row[]>>('/erp/'+url,undefined,true);return}
      const query={page:state.page,size:15,keyword:state.search,state:state.status,shop:scope==='shop'}
      const result=await get<JobPage>('/erp/'+url,query,true)
      if(current!==sequence)return
      state.total=result.total
      state.page=validPage(query.page,result.total,query.size)
      if(state.page!==query.page){await load(saved);return}
      state.data.rows=result.rows
    }catch(e){if(current===sequence)state.error=readError(e,saved===true)}
    finally{if(current===sequence)state.loading=false}
  }
  function search(page=1,delay=0){
    if(!scope)return
    window.clearTimeout(timer)
    state.page=page
    timer=window.setTimeout(()=>load(),delay)
  }
  async function options(group:'plan'|'issue'|'dispatch'){
    if(state.optionsBusy)return false
    state.optionsBusy=true
    try{
      Object.assign(state.data,await get<Record<string,Row[]>>('/erp/'+url+'/options',{group}))
      return true
    }catch{return false}
    finally{state.optionsBusy=false}
  }
  function open(title:string,path:string,fields:Field[]=[],values:Row={},hint='',wide=false){
    state.fields=fields;state.endpoint=path;state.hint=hint;state.wide=wide
    const preset=Object.fromEntries(fields.map(f=>[f.key,f.initial??(f.type==='date'?day():f.type==='integer'?1:undefined)]))
    state.invalid='';state.draft={...preset,...values};state.dialog=title
  }
  async function submit(){
    if(state.saving)return
    const empty=state.fields.find(f=>!f.optional&&!String(state.draft[f.key]??'').trim())
    state.invalid=empty?.key||''
    if(empty){document.querySelector<HTMLInputElement>(`.ops-form [data-field="${empty.key}"] input`)?.focus();return}
    state.saving=true
    try{
      await post('/erp/'+state.endpoint,{id:request.for(state.endpoint,state.draft),...state.draft})
      request.done()
      const title=state.dialog
      state.dialog='';await load(true)
      if(!state.error)ElMessage.success(title+'成功')
    }catch{/* request reports the server's validation message; preserve the draft and request ID for retries */}
    finally{state.saving=false}
  }
  if(!scope)onMounted(load)
  onActivated(()=>{
    if(scope&&route.query.keyword){state.search=String(route.query.keyword);state.page=1;state.status=''}
    load()
  })
  onDeactivated(()=>window.clearTimeout(timer))
  return {state,items,rows,load,open,submit,search,options}
}
export type OperationsDesk=ReturnType<typeof useOperations>
