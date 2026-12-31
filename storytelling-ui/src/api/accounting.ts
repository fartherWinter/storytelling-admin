import {get,post} from './chronos'
import {ref,computed,watch,onActivated,onDeactivated} from 'vue'
import {useRoute} from 'vue-router'
import {can} from '@/utils/permission'
import {ElMessage} from 'element-plus'
import {readError,requestNumber} from '@/utils/feedback'
export type Row=Record<string,any>
export type Settings={book:{name:string;currency:string;period:string;today:string};accounts:Row[];centers:Row[];periods:Row[]}
export const permitted=(action:string)=>can(`erp:accounting:${action}`)
export const amount=(v:unknown)=>v==null?'—':Number(v).toLocaleString('zh-CN',{minimumFractionDigits:2,maximumFractionDigits:2})
export const labels:Record<string,string>={
  ASSET:'资产',CASH:'资金',LIABILITY:'负债',EQUITY:'权益',INCOME:'收入',EXPENSE:'费用',
  CUSTOMER:'客户',SUPPLIER:'供应商',PROJECT:'项目',CENTER:'成本中心',WAREHOUSE:'仓库',DEPARTMENT:'部门',NONE:'无',
  OPERATING:'经营活动',INVESTING:'投资活动',FINANCING:'筹资活动',INTERNAL:'内部转账',SALE:'销售',PURCHASE:'采购',TRANSFER:'转账',
  DRAFT:'待复核',APPROVED:'待过账',REJECTED:'已驳回',POSTED:'已过账',CREATE:'编制',ADJUST:'调额',RESERVE:'占用',
  EXECUTE:'执行',RELEASE:'释放',ASSIGN:'领用',COUNT:'盘点',BUY:'购置',DISPOSE:'处置',DEPRECIATE:'折旧'
}
const base='/erp/accounting/'
export const read=<T=Row>(path:string,params?:object)=>get<T>(base+path,params,true)
export function useBooks(tabs:string[],query:(tab:string,period:string)=>Promise<Row>) {
  const route=useRoute(),tab=computed(()=>route.path.split('/').pop()||'')
  const settings=ref<Settings>({book:{name:'',currency:'CNY',period:'',today:''},accounts:[],periods:[],centers:[]})
  const period=ref(''),data=ref<Row>({}),loading=ref(false),saving=ref(false),error=ref('')
  const request=requestNumber()
  let sequence=0,active=true
  async function load(saved=false) {
    if(!active||!tabs.includes(tab.value))return
    const token=++sequence,view=tab.value
    loading.value=true
    error.value=''
    try {
      const s=await read<Settings>('settings')
      if(token!==sequence)return
      settings.value=s
      if(!period.value||!s.periods.some(p=>p.period===period.value))period.value=s.book.period||s.book.today.slice(0,7)
      const next=s.book.period||view==='book'||view==='budgets'?await query(view,period.value):{}
      if(token===sequence)data.value=next
    }catch(e){if(token===sequence)error.value=readError(e,saved===true)}
    finally{if(token===sequence)loading.value=false}
  }
  async function send(path:string,input:unknown,success='已保存') {
    if(saving.value)return false
    saving.value=true
    error.value=''
    try {
      await post(base+path,{id:request.for(path,input),data:input})
      request.done()
      if(path==='periods/close'||path==='openings')period.value=''
      await load(true)
      if(!error.value)ElMessage.success(success)
      return true
    }catch{return false}
    finally{saving.value=false}
  }
  watch(tab,()=>{if(active&&tabs.includes(tab.value)){data.value={};period.value='';void load()}},{immediate:true})
  onDeactivated(()=>{active=false;sequence++})
  onActivated(()=>{if(!active){active=true;data.value={};void load()}})
  return {tab,settings,period,data,loading,saving,error,send,load}
}
