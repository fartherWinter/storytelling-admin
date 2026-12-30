import { computed, onActivated, onMounted, reactive } from 'vue'
import { ElMessage } from 'element-plus'
import { get, post } from './chronos'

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
export function useOperations(url:string) {
  const state=reactive({loading:false,saving:false,error:'',search:'',data:{} as Record<string,Row[]>,
    dialog:'',endpoint:'',draft:{} as Row,fields:[] as Field[],hint:'',wide:false})
  const items=(key:string)=>state.data[key]??[]
  const rows=computed(()=>items('rows').filter(row=>!state.search||Object.values(row).some(v=>String(v??'').toLowerCase().includes(state.search.toLowerCase()))))
  async function load(){
    if(state.loading)return
    state.loading=true;state.error=''
    try{state.data=await get<Record<string,Row[]>>('/erp/'+url)}
    catch{state.error='数据读取失败，请刷新重试。'}
    finally{state.loading=false}
  }
  function open(title:string,path:string,fields:Field[]=[],values:Row={},hint='',wide=false){
    state.fields=fields;state.endpoint=path;state.hint=hint;state.wide=wide
    const preset=Object.fromEntries(fields.map(f=>[f.key,f.initial??(f.type==='date'?day():f.type==='integer'?1:undefined)]))
    state.draft={id:crypto.randomUUID(),...preset,...values};state.dialog=title
  }
  async function submit(){
    if(state.saving)return
    const empty=state.fields.find(f=>!f.optional&&!String(state.draft[f.key]??'').trim())
    if(empty){ ElMessage.warning('请填写'+empty.label); return }
    state.saving=true
    try{
      await post('/erp/'+state.endpoint,state.draft)
      ElMessage.success(state.dialog+'成功'); state.dialog=''; await load()
    }catch{/* request reports the server's validation message; preserve the draft and request ID for retries */}
    finally{state.saving=false}
  }
  onMounted(load);onActivated(load)
  return {state,items,rows,load,open,submit}
}
export type OperationsDesk=ReturnType<typeof useOperations>
