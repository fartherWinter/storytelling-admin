<script setup lang="ts">
import PendingSources from './PendingSources.vue'
import {computed,ref,watch} from 'vue'
import {ElMessageBox} from 'element-plus'
import {amount,labels,permitted,read,useBooks,type Row} from '@/api/accounting'
import AccountingPage from './AccountingPage.vue'
const {tab,settings,period,data,error,loading,saving,load,send}=useBooks(['vouchers','ledger','statements','periods'],async(t,p)=>{
  if(t==='periods')return {checks:await read('periods/checks')}
  if(t==='vouchers')return {records:await read('vouchers',{period:p})}
  return read('statements',{period:p})
})
const line=()=>({account:'',debit:0,credit:0,auxiliary:'',department:'',project:'',flow:'OPERATING'})
const lines=ref<Row[]>([]),memo=ref(''),draft=ref(false),details=ref<Row[]>([]),title=ref(''),statement=ref('balance')
const variance=computed(()=>lines.value.reduce((s,r)=>s+Math.round((r.debit||0)*100)-Math.round((r.credit||0)*100),0)/100)
const cash=(code:string)=>settings.value.accounts.some(a=>a.code===code&&a.category==='CASH')
const cols:Record<string,string>={assets:'资产',liabilities:'负债',equity:'所有者权益（含未结转损益）',income:'收入',expenses:'费用',gross:'毛利',profit:'本期利润',openingCash:'期初现金',cashChange:'现金净增加',cash:'期末现金',debit:'本期借方',credit:'本期贷方'}
const fields=computed(()=>tab.value==='ledger'?['debit','credit']:statement.value==='balance'?['assets','liabilities','equity']:statement.value==='profit'?['income','expenses','gross','profit']:['openingCash','cashChange','cash'])
const rows=computed<Row[]>(()=>(data.value.trial||[]).filter((r:Row)=>tab.value==='ledger'||(statement.value==='profit'?
  ['INCOME','EXPENSE'].includes(r.category):statement.value==='cash'?r.category==='CASH':!['INCOME','EXPENSE'].includes(r.category))))
watch([tab,period],()=>{title.value='';draft.value=false})
function start(){memo.value='';lines.value=[line(),line()];draft.value=true}
async function save(){if(await send('vouchers',{memo:memo.value,lines:lines.value},'凭证已送复核'))draft.value=false}
async function review(v:Row,action:string){
  let reason=''
  if(action==='REVERSE'){
    const result=await ElMessageBox.prompt('将在当前期间生成一张待复核的反向凭证，请填写原因。','冲销凭证').catch(()=>null)
    if(!result)return
    reason=result.value
  }
  await send('vouchers/action',{voucherId:v.id,action,reason})
}
async function drill(r:Row,kind:string){
  try {
    const response=await read<Row[]>('lines',{period:period.value,voucherId:kind==='voucher'?r.id:undefined,account:kind==='account'?r.code:undefined})
    details.value=kind==='flow'?response.filter(l=>l.cash_flow===r.category):response
    title.value=kind==='voucher'?`凭证 #${r.id} · ${r.memo}`:kind==='flow'?labels[r.category]:`${r.code} ${r.name} · 当期分录`
  }catch(e){error.value=(e as Error).message}
}
async function close(){
  const p=settings.value.book.period
  if(await ElMessageBox.confirm(`${p} 损益将转入未分配利润并锁定本期，单据改在下一期入账。`,'结转并结账',{type:'warning'}).then(()=>true,()=>false))
    await send('periods/close',p,'已结账并开启下月')
}
function csv(){
  const table:unknown[][]=[['账套',settings.value.book.name,'期间',period.value],...fields.value.map(k=>[cols[k],data.value.totals[k]]),
    ['科目','名称','类别','期初余额','借方','贷方','期末余额','本期净发生（不含结转）'],
    ...rows.value.map(r=>[r.code,r.name,labels[r.category],r.opening,r.debit,r.credit,r.balance,r.activity])]
  if(statement.value==='cash')table.push(['现金流分类','流入','流出','净额'],...data.value.flows.map((r:Row)=>[labels[r.category],r.inflow,r.outflow,r.net]))
  function cell(v:unknown){
    const value=String(v??'')
    return '"'+(typeof v==='string'&&/^\s*[=+\-@]/.test(value)?"'":"")+value.replaceAll('"','""')+'"'
  }
  const url=URL.createObjectURL(new Blob(['\ufeff'+table.map(r=>r.map(cell).join(',')).join('\r\n')],{type:'text/csv;charset=utf-8'}))
  const a=document.createElement('a');a.href=url;a.download=`${period.value}-${tab.value==='ledger'?'trial':statement.value}.csv`;a.click()
  setTimeout(()=>URL.revokeObjectURL(url),500)
}
</script>
<template>
  <AccountingPage :settings="settings" :loading="loading" :error="error" :historic="tab!=='periods'" v-model:period="period" @reload="load">
    <template #actions>
      <el-button v-if="tab==='vouchers'&&permitted('prepare')&&period&&period===settings.book.period" type="primary" @click="start">新增凭证</el-button>
      <el-button v-if="['ledger','statements'].includes(tab)&&data.totals" @click="csv">导出 CSV</el-button>
    </template>
    <template v-if="tab==='vouchers'">
      <el-table :data="data.records" empty-text="本期暂无凭证">
        <el-table-column label="凭证号" width="98"><template #default="{row}"><el-button link type="primary" @click="drill(row,'voucher')">记 #{{row.id}}</el-button></template></el-table-column>
        <el-table-column prop="memo" label="摘要" min-width="165"/><el-table-column prop="source" label="业务来源" min-width="136" show-overflow-tooltip/>
        <el-table-column prop="amount" label="金额" min-width="118" align="right"/><el-table-column prop="maker" label="制单" min-width="95"/>
        <el-table-column prop="checker" label="复核" min-width="95"/><el-table-column label="状态" min-width="88"><template #default="{row}">{{labels[row.status]}}</template></el-table-column>
        <el-table-column label="操作" fixed="right" width="130"><template #default="{row}">
          <template v-if="row.status==='DRAFT'&&permitted('review')"><el-button link type="primary" :disabled="saving" @click="review(row,'APPROVE')">通过</el-button><el-button link :disabled="saving" @click="review(row,'REJECT')">驳回</el-button></template>
          <el-button v-if="row.status==='APPROVED'&&permitted('post')" link type="primary" :disabled="saving" @click="review(row,'POST')">过账</el-button>
          <el-button v-if="row.status==='POSTED'&&row.source.startsWith('MANUAL:')&&permitted('post')" link type="primary" :disabled="saving" @click="review(row,'REVERSE')">冲销</el-button>
        </template></el-table-column>
      </el-table>
    </template>
    <template v-if="tab==='periods'">
      <h3>结账前检查</h3>
      <div class="finance-stats"><div v-for="(n,k) in data.checks" :key="k"><small>{{k}}</small><strong :style="{color:n?'var(--el-color-warning)':'var(--el-color-success)'}">{{n||'通过'}}</strong></div></div>
      <PendingSources/>
      <div class="finance-tools"><el-button v-if="permitted('close')" type="primary" :loading="saving" :disabled="!data.checks||Object.values(data.checks).some(Number)" @click="close">结转损益并结账</el-button>
        <span class="finance-hint">结账后不可回写，当前月份的损益会保留在利润表。</span></div>
      <el-table :data="settings.periods"><el-table-column prop="period" label="期间"/><el-table-column label="状态"><template #default="{row}">{{row.closed_at?'已结账':'开放'}}</template></el-table-column>
        <el-table-column prop="closed_at" label="结账时间" min-width="185"/><el-table-column prop="closed_by" label="操作人 ID"/></el-table>
    </template>
    <template v-if="['ledger','statements'].includes(tab)&&data.totals">
      <el-radio-group v-if="tab==='statements'" v-model="statement"><el-radio-button value="balance">资产负债表</el-radio-button><el-radio-button value="profit">利润表</el-radio-button><el-radio-button value="cash">现金流量表</el-radio-button></el-radio-group>
      <div class="finance-stats"><div v-for="k in fields" :key="k"><small>{{cols[k]}}</small><strong>{{amount(data.totals[k])}}</strong></div>
        <el-tag v-if="tab==='ledger'" :type="data.totals.debit===data.totals.credit?'success':'danger'">{{data.totals.debit===data.totals.credit?'试算平衡':'借贷不平'}}</el-tag>
      </div>
      <el-table v-if="tab==='statements'&&statement==='cash'" :data="data.flows">
        <el-table-column label="现金流分类" min-width="128"><template #default="{row}"><el-button type="primary" link @click="drill(row,'flow')">{{labels[row.category]}}</el-button></template></el-table-column>
        <el-table-column prop="inflow" label="流入"/><el-table-column prop="outflow" label="流出"/><el-table-column prop="net" label="净额"/>
      </el-table>
      <div class="finance-hint">科目余额借方为正、贷方为负。点击科目查阅当期已过账分录。</div>
      <el-table :data="rows">
        <el-table-column label="科目" min-width="185"><template #default="{row}"><el-button type="primary" link @click="drill(row,'account')">{{row.code}} {{row.name}}</el-button></template></el-table-column>
        <el-table-column label="类别" width="88"><template #default="{row}">{{labels[row.category]}}</template></el-table-column>
        <el-table-column v-if="tab==='statements'&&statement==='profit'" label="本期发生（不含结转）" min-width="153" align="right"><template #default="{row}">{{amount(row.category==='INCOME'?-row.activity:row.activity)}}</template></el-table-column>
        <template v-else>
          <el-table-column v-for="(v,k) in {opening:'期初余额',debit:'本期借方',credit:'本期贷方',balance:'期末余额'}" :key="k" :label="v" min-width="115" align="right"><template #default="{row}">{{amount(row[k])}}</template></el-table-column>
        </template>
      </el-table>
    </template>
    <el-drawer v-if="title" :model-value="true" size="min(980px,100vw)" append-to-body :title="title" @close="title=''">
      <el-table :data="details"><el-table-column prop="voucher_id" label="凭证号"/><el-table-column prop="memo" label="摘要" min-width="155"/>
        <el-table-column prop="name" label="科目" min-width="114"/><el-table-column prop="debit" label="借方" min-width="106"/><el-table-column prop="credit" label="贷方" min-width="106"/>
        <el-table-column prop="auxiliary" label="辅助" min-width="100"/><el-table-column prop="department" label="部门"/><el-table-column prop="project" label="项目"/>
      </el-table>
    </el-drawer>
    <el-dialog v-if="draft" :model-value="true" class="finance-dialog" append-to-body title="手工凭证" width="min(1050px,97vw)" @close="draft=false">
      <el-input v-model.trim="memo" maxlength="200" placeholder="凭证摘要"/>
      <el-table :data="lines">
        <el-table-column label="科目" width="180"><template #default="{row}"><el-select v-model="row.account" filterable>
          <el-option v-for="a in settings.accounts" :key="a.code" :value="a.code" :label="a.code+' '+a.name"/>
        </el-select></template></el-table-column>
        <el-table-column v-for="(v,k) in {debit:'借方',credit:'贷方'}" :key="k" :label="v" width="146"><template #default="{row}"><el-input-number v-model="row[k]" :precision="2" :controls="false" :min="0"/></template></el-table-column>
        <el-table-column v-for="(v,k) in {auxiliary:'辅助 / 成本中心',department:'部门',project:'项目'}" :key="k" :label="v" width="120"><template #default="{row}"><el-input v-model.trim="row[k]"/></template></el-table-column>
        <el-table-column label="现金流" width="138"><template #default="{row}"><el-select v-if="cash(row.account)" v-model="row.flow"><el-option v-for="a in ['OPERATING','INVESTING','FINANCING']" :key="a" :label="labels[a]" :value="a"/></el-select></template></el-table-column>
        <el-table-column width="60"><template #default="{$index}"><el-button link @click="lines.splice($index,1)">移除</el-button></template></el-table-column>
      </el-table>
      <p><el-button @click="lines.push(line())">添加分录</el-button>　借贷差额 {{amount(variance)}}</p>
      <div class="finance-hint">应收应付、预收预付、存货及固定资产请通过对应业务登记。</div>
      <template #footer><el-button @click="draft=false">取消</el-button><el-button type="primary" :loading="saving" :disabled="!!variance||lines.length<2" @click="save">送交复核</el-button></template>
    </el-dialog>
  </AccountingPage>
</template>
