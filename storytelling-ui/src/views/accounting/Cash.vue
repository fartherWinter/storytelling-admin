<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {ElMessage} from 'element-plus'
import {can} from '@/utils/permission'
import AccountingPage from './AccountingPage.vue'
import {amount,labels,permitted,read,useBooks,type Row} from '@/api/accounting'
const {settings,data,tab,error,loading,saving,load,send}=useBooks(['cash','bank','invoices'],t=>read(t==='cash'?'funds':t))
const dialog=ref(''),form=ref<Row>({}),splits=ref<Record<string,number>>({}),csv=ref('')
const validate=ref(false)
const partners=computed(()=>(data.value.partners||[]).filter((r:Row)=>r.kind===form.value.kind))
const orders=computed<Row[]>(()=>(data.value.orders||[]).filter((r:Row)=>r.kind===form.value.kind&&r.partnerId===form.value.partnerId&&r.balance>0))
const chosen=computed(()=>orders.value.map(r=>({orderId:r.id,amount:splits.value[r.id]})).filter(s=>s.amount>0))
const left=computed(()=>Number(form.value.amount)-chosen.value.reduce((s,r)=>s+r.amount,0))
const candidates=(r:Row)=>(data.value.lines||[]).filter((l:Row)=>r.account===l.account&&Number(r.amount)===Number(l.amount))
const cashLabels:Record<string,string>={SALE:'收款',PURCHASE:'付款',TRANSFER:'转账'}
watch(tab,()=>dialog.value='')
function start(name:string,row?:Row) {
  validate.value=false
  dialog.value=name
  splits.value={}
  form.value={kind:'SALE',account:'1002',target:'1001',note:'',amount:0,rate:0}
  if(name==='核销预收付'&&row)form.value={cashId:row.id,kind:row.kind,partnerId:row.partner_id,amount:row.unapplied}
  if(name==='红冲发票'&&row)form.value={original:row.number,gross:row.reversible,rate:row.rate}
}
async function submit() {
  const f=form.value
  let ok=false
  if(tab.value==='cash') {
    validate.value=true
    if(!f.cashId&&(!(f.amount>0)||(f.kind!=='TRANSFER'&&!f.partnerId)))return
    ok=f.cashId?await send('allocations',{cashId:f.cashId,splits:chosen.value}):await send('funds',{...f,splits:chosen.value})
  }else if(tab.value==='invoices')ok=await send('invoices',f)
  else {
    const rows=csv.value.trim().split(/\r?\n/).map(raw=>{
      const [reference,date,account,number,...notes]=raw.split(/[,，\t]/).map(t=>t.trim())
      return {reference,date,account,amount:Number(number),note:notes.join('，')}
    })
    if(rows.some(r=>!r.reference||!/^\d{4}-\d{2}-\d{2}$/.test(r.date)||!r.account||!Number.isFinite(r.amount)))return ElMessage.warning('请按提示核对每行的流水号、日期、科目及金额')
    ok=await send('bank/import',rows)
  }
  if(ok){dialog.value='';csv.value=''}
}
async function file(e:Event){
  const input=e.target as HTMLInputElement
  if(input.files?.[0])csv.value=await input.files[0].text()
}
</script>
<template>
  <AccountingPage :settings="settings" :loading="loading" :error="error" @reload="load">
    <template #actions>
      <el-button v-if="settings.book.period&&tab==='invoices'&&permitted('bill')" type="primary" @click="start('登记发票')">登记发票</el-button>
      <el-button v-if="settings.book.period&&tab!=='invoices'&&permitted('pay')" type="primary" @click="start(tab==='bank'?'导入银行流水':'登记收付')">{{tab==='bank'?'导入流水':'收付与转账'}}</el-button>
    </template>
    <template v-if="tab==='cash'">
      <div class="finance-stats"><div v-for="f in data.funds" :key="f.code"><small>{{f.code}}　{{f.name}}</small><strong>¥ {{amount(f.balance)}}</strong></div></div>
      <div class="finance-hint">仅登记实际收付。原订单直接核销的款项需在「存货成本与毛利」同步后纳入余额。</div>
      <el-table :data="data.payments" empty-text="暂无资金登记">
        <el-table-column prop="period" label="期间" width="100"/><el-table-column label="类型"><template #default="{row}">{{cashLabels[row.kind]}}</template></el-table-column>
        <el-table-column prop="account" label="资金科目" width="90"/><el-table-column label="往来 / 调入" min-width="150"><template #default="{row}">{{row.partner||row.target}}</template></el-table-column>
        <el-table-column prop="amount" label="金额" min-width="100" align="right"/><el-table-column prop="unapplied" label="预收付余额" min-width="110" align="right"/>
        <el-table-column prop="note" label="凭据" min-width="150"/><el-table-column label="操作" width="90" fixed="right"><template #default="{row}">
          <el-button v-if="Number(row.unapplied)>0&&permitted('pay')" link type="primary" @click="start('核销预收付',row)">分摊</el-button>
        </template></el-table-column>
      </el-table>
      <h3>核销明细</h3>
      <p>资金登记即时过账，分摊只核销往来，不再次收付款。</p>
      <el-table :data="data.allocations"><el-table-column label="资金单" prop="cash_id" min-width="160" show-overflow-tooltip/><el-table-column label="订单号" min-width="165">
        <template #default="{row}"><router-link v-if="can('erp:settlement:list')" :to="{path:'/trade/settlements',query:{orderId:row.order_id,from:'cash'}}">{{row.order_no}}</router-link><span v-else>{{row.order_no}}</span></template>
      </el-table-column><el-table-column label="核销金额" align="right" min-width="110"><template #default="{row}">{{amount(row.amount)}}</template></el-table-column></el-table>
    </template>
    <template v-if="tab==='bank'">
      <h3>银行流水匹配</h3>
      <el-table :data="data.bank">
        <el-table-column prop="booked_on" label="日期" width="122"/><el-table-column prop="reference_no" label="流水号" min-width="130"/>
        <el-table-column prop="account" label="账户"/><el-table-column prop="amount" label="金额" min-width="100"/><el-table-column prop="note" label="摘要" min-width="110"/>
        <el-table-column label="匹配同账户同金额分录" min-width="270"><template #default="{row}">
          <span v-if="row.line_id">已核对 · 分录 #{{row.line_id}}</span>
          <div v-else-if="permitted('pay')" class="finance-tools"><el-select v-model="row.selected" filterable placeholder="选择分录">
            <el-option v-for="l in candidates(row)" :key="l.id" :value="l.id" :label="`#${l.id} ${l.memo}`"/></el-select>
            <el-button :loading="saving" :disabled="!row.selected" @click="send('bank/match',{reference:row.reference_no,lineId:row.selected})">核对</el-button>
          </div><span v-else>待核对</span>
        </template></el-table-column>
      </el-table>
      <h3>未匹配资金分录</h3>
      <el-table :data="data.lines"><el-table-column prop="id" label="分录"/><el-table-column prop="period" label="期间"/><el-table-column prop="account" label="账户"/><el-table-column prop="amount" label="金额"/><el-table-column prop="memo" label="摘要" min-width="165"/></el-table>
    </template>
    <template v-if="tab==='invoices'">
      <div class="finance-hint">按订单净履约额匹配含税发票，红冲金额抵减原票。仅用于内部登记和价税分离。</div>
      <el-table :data="data.bills"><el-table-column prop="period" label="期间" width="98"/><el-table-column prop="number" label="发票号" min-width="130"/>
        <el-table-column prop="order_no" label="原单" min-width="165"/><el-table-column label="业务"><template #default="{row}">{{labels[row.kind]}}</template></el-table-column>
        <el-table-column prop="gross" label="价税合计" min-width="105"/><el-table-column prop="rate" label="税率 %"/><el-table-column prop="tax" label="税额"/>
        <el-table-column prop="original_no" label="原票号" min-width="120"/><el-table-column label="操作" fixed="right" width="78"><template #default="{row}">
          <el-button v-if="!row.original_no&&row.reversible>0&&permitted('bill')" link type="primary" @click="start('红冲发票',row)">红冲</el-button>
        </template></el-table-column>
      </el-table>
      <h3>订单开票差额</h3>
      <el-table :data="data.orders"><el-table-column prop="orderNo" label="原单" min-width="165"/><el-table-column prop="partner" label="往来单位" min-width="130"/><el-table-column prop="posted" label="净履约"/><el-table-column prop="unbilled" label="待开票 / 负数待冲红" min-width="150"/></el-table>
    </template>
    <el-dialog v-if="dialog" :model-value="true" :title="dialog" class="finance-dialog" append-to-body width="min(650px,96vw)" @close="dialog=''">
      <el-form label-position="top" @submit.prevent>
        <template v-if="tab==='cash'">
          <template v-if="!form.cashId"><el-form-item label="业务"><el-radio-group v-model="form.kind" @change="form.partnerId=undefined;splits={}"><el-radio-button v-for="(v,k) in cashLabels" :key="k" :value="k">{{v}}</el-radio-button></el-radio-group></el-form-item>
            <div class="finance-grid"><el-form-item label="资金账户"><el-select v-model="form.account"><el-option v-for="r in data.funds" :key="r.code" :value="r.code" :label="r.name"/></el-select></el-form-item>
              <el-form-item v-if="form.kind==='TRANSFER'" label="转入账户"><el-select v-model="form.target"><el-option v-for="r in data.funds" :key="r.code" :value="r.code" :label="r.name"/></el-select></el-form-item>
              <el-form-item v-else label="往来单位" :error="validate&&!form.partnerId?'请选择往来单位':''"><el-select filterable v-model="form.partnerId" @change="splits={}"><el-option v-for="r in partners" :key="r.id" :value="r.id" :label="r.name"/></el-select></el-form-item>
              <el-form-item label="实际金额" :error="validate&&!(form.amount>0)?'请输入大于零的金额':''"><el-input-number v-model="form.amount" :min="0" :controls="false" :precision="2"/></el-form-item>
              <el-form-item label="收付凭据或摘要"><el-input v-model.trim="form.note" maxlength="200"/></el-form-item>
            </div>
          </template>
          <template v-if="form.kind!=='TRANSFER'"><el-table :data="orders" empty-text="暂无同单位可核销订单">
            <el-table-column prop="orderNo" label="订单" min-width="164"/><el-table-column prop="balance" label="未结金额" min-width="95"/>
            <el-table-column label="本次核销" width="152"><template #default="{row}"><el-input-number v-model="splits[row.id]" :controls="false" :precision="2" :min="0" :max="Number(row.balance)"/></template></el-table-column>
          </el-table><p>分摊后{{form.kind==='SALE'?'预收':'预付'}}余额：¥ {{amount(left)}}</p></template>
        </template>
        <template v-if="tab==='invoices'">
          <el-form-item label="发票号"><el-input v-model.trim="form.number" maxlength="64"/></el-form-item>
          <el-form-item label="对应订单" v-if="!form.original"><el-select v-model="form.orderId" filterable><el-option v-for="r in data.orders" :key="r.id" :value="r.id" :disabled="r.unbilled<=0" :label="`${r.orderNo} · ${r.partner} · 待开 ${amount(r.unbilled)}`"/></el-select></el-form-item>
          <p v-else>原票 {{form.original}}，红冲金额填正数</p>
          <div class="finance-grid"><el-form-item label="价税合计"><el-input-number v-model="form.gross" :controls="false" :min="0" :precision="2"/></el-form-item>
            <el-form-item label="税率（%）"><el-input-number v-model="form.rate" :controls="false" :min="0" :max="100" :disabled="!!form.original"/></el-form-item></div>
        </template>
        <template v-if="tab==='bank'"><p>每行：流水号，日期，账户科目，带符号金额，备注。收款为正，付款为负。</p>
          <input type="file" accept=".csv,.txt" @change="file"/>
          <el-input v-model="csv" type="textarea" :rows="7" placeholder="BK001,2026-12-10,1002,1200.00,货款"/>
        </template>
      </el-form>
      <template #footer><el-button @click="dialog=''">取消</el-button><el-button type="primary" :loading="saving" @click="submit">确认</el-button></template>
    </el-dialog>
  </AccountingPage>
</template>
