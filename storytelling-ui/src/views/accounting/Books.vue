<script setup lang="ts">
import PendingSources from './PendingSources.vue'
import {computed,reactive,ref,watch} from 'vue'
import {ElMessageBox} from 'element-plus'
import {amount,labels,permitted,read,useBooks,type Row} from '@/api/accounting'
import AccountingPage from './AccountingPage.vue'
const {settings,data,period,tab,error,loading,saving,load,send}=useBooks(['book','cost'],(t,p)=>t==='book'?read('openings'):read('costs',{period:p}))
const form=reactive({name:'',period:'',bank:0,cash:0,capital:0})
const earnings=ref(0)
const account=reactive({code:'',name:'',category:'ASSET',auxiliary:'NONE'})
const center=reactive({name:'',department:''})
const value=ref<Record<number,number>>({})
watch(settings,s=>{if(!form.period)form.period=s.book.today.slice(0,7)})
const total=computed(()=>{
  let cents=Math.round(form.cash*100)+Math.round(form.bank*100)
  for(const r of (data.value.positions||[]))cents+=Math.round((r.unitCost||0)*100)*r.quantity
  for(const r of (data.value.orders||[]))cents+=Math.round(r.balance*100)*(r.kind==='SALE'?1:-1)
  return cents/100
})
const pending=computed(()=>(data.value.pending||[]).filter((r:Row)=>r.quantity>0&&!r.kind&&Number(r.operation)!==3&&!/^OP:(R|F):/.test(r.document)))
async function open() {
  if(!await ElMessageBox.confirm(`将以 ${form.period} 为首期，冻结当前往来和库存，启用后无法重复初始化。`,'启用账套',{type:'warning'}).then(()=>true,()=>false))return
  const positions=data.value.positions.map((r:Row)=>({productId:r.productId,warehouseId:r.warehouseId,quantity:r.quantity,unitCost:r.unitCost}))
  const other=earnings.value?[{account:'4104',debit:Math.max(0,-earnings.value),credit:Math.max(0,earnings.value)}]:[]
  await send('openings',{...form,positions,other},'账套已启用')
}
async function sync(){if(await send('sync',value.value,'已同步库存和核销凭证'))value.value={}}
</script>
<template>
  <AccountingPage :settings="settings" :loading="loading" :error="error" :historic="tab==='cost'" v-model:period="period" @reload="load">
    <template v-if="tab==='book'">
      <template v-if="!settings.book.period">
        <h3>核实期初余额</h3>
        <div class="finance-hint">启用时按当前实际余额建账。请逐仓确认每件成本，零成本也须明确填 0。历史流水不重复制证。</div>
        <el-form inline label-position="top" :disabled="!permitted('configure')">
          <el-form-item label="公司名称"><el-input v-model.trim="form.name" maxlength="100"/></el-form-item>
          <el-form-item label="启用期间"><el-date-picker type="month" v-model="form.period" value-format="YYYY-MM"/></el-form-item>
          <el-form-item label="库存现金"><el-input-number v-model="form.cash" :controls="false" :min="0" :precision="2"/></el-form-item>
          <el-form-item label="银行余额"><el-input-number v-model="form.bank" :controls="false" :min="0" :precision="2"/></el-form-item>
          <el-form-item label="实收资本"><el-input-number v-model="form.capital" :controls="false" :min="0" :precision="2"/></el-form-item>
          <el-form-item label="未分配利润（亏损为负）"><el-input-number v-model="earnings" :controls="false" :precision="2"/></el-form-item>
        </el-form>
        <el-table :data="data.positions" max-height="350" empty-text="暂无期初库存">
          <el-table-column prop="product" label="期初商品" min-width="155"/><el-table-column prop="warehouse" label="仓库" min-width="90"/>
          <el-table-column prop="quantity" label="现存量" width="90" align="right"/>
          <el-table-column label="确认成本 / 件" min-width="175"><template #default="{row}"><el-input-number :disabled="!permitted('configure')" v-model="row.unitCost" :controls="false" :min="0" :precision="2" placeholder="请填写"/></template></el-table-column>
        </el-table>
        <el-table v-if="data.orders?.length" :data="data.orders" max-height="260">
          <el-table-column prop="orderNo" label="原单" min-width="160"/><el-table-column prop="partner" label="往来单位" min-width="160"/>
          <el-table-column label="应收为正 / 应付为负" width="165" align="right"><template #default="{row}">{{amount(row.kind==='SALE'?row.balance:-row.balance)}}</template></el-table-column>
        </el-table>
        <div class="finance-tools">
          <span>期初净资产 ¥{{amount(total)}}　借贷差额 ¥{{amount(total-form.capital-earnings)}}</span>
          <el-button v-if="permitted('configure')" type="primary" :disabled="!data.positions||!!Math.round((total-form.capital-earnings)*100)" :loading="saving" @click="open">确认启用</el-button>
        </div>
      </template>
      <h3>会计科目</h3>
      <el-form inline v-if="permitted('configure')">
        <el-input v-model.trim="account.code" placeholder="4 至 20 位编号"/><el-input v-model.trim="account.name" placeholder="科目名称"/>
        <el-select v-model="account.category"><el-option v-for="k in ['CASH','ASSET','LIABILITY','EQUITY','INCOME','EXPENSE']" :key="k" :label="labels[k]" :value="k"/></el-select>
        <el-select v-model="account.auxiliary"><el-option v-for="k in ['NONE','DEPARTMENT','CENTER','PROJECT','CUSTOMER','SUPPLIER','WAREHOUSE']" :key="k" :label="'辅助核算 · '+labels[k]" :value="k"/></el-select>
        <el-button :loading="saving" @click="send('accounts',account)">新增科目</el-button>
      </el-form>
      <el-table :data="settings.accounts" max-height="380">
        <el-table-column prop="code" label="编号"/><el-table-column prop="name" label="名称" min-width="130"/>
        <el-table-column label="类别"><template #default="{row}">{{labels[row.category]}}</template></el-table-column>
        <el-table-column label="辅助核算"><template #default="{row}">{{labels[row.auxiliary]}}</template></el-table-column>
      </el-table>
      <h3>成本中心</h3>
      <el-form inline v-if="permitted('configure')"><el-input v-model.trim="center.name" placeholder="中心名称"/><el-input v-model.trim="center.department" placeholder="所属部门"/>
        <el-button :loading="saving" @click="send('centers',center)">新增中心</el-button></el-form>
      <el-table :data="settings.centers"><el-table-column prop="name" label="中心"/><el-table-column prop="department" label="部门"/></el-table>
      <el-table v-if="data.snapshot?.length" :data="data.snapshot"><el-table-column prop="order_no" label="期初原单"/><el-table-column prop="partner" label="单位"/><el-table-column prop="balance" label="期初未结"/></el-table>
    </template>
    <template v-else>
      <div class="finance-stats">
        <div><small>本期销售毛利（含税成交额口径）</small><strong>{{amount(data.gross)}}</strong></div>
        <div><small>待计价库存流水</small><strong>{{data.pending?.length||0}}</strong></div>
        <div><small>待同步原单核销</small><strong>{{data.pendingCash||0}}</strong></div>
        <div><small>待计提工时 / 待结清工单</small><strong>{{data.pendingLabor||0}} / {{data.pendingJobs||0}}</strong></div>
        <el-button v-if="permitted('sync')" type="primary" :loading="saving" @click="sync">同步计价并制证</el-button>
        <PendingSources/>
      </div>
      <p class="finance-hint">按库存流水顺序分仓移动加权。同步写入当前开放期间，原单收付默认计入银行存款。未关联采购的入库须确认成本；启用前的退货需补录原成本。</p>
      <el-table v-if="data.pending?.length" :data="data.pending" max-height="320">
        <el-table-column prop="document" label="待同步单号" min-width="180" show-overflow-tooltip/><el-table-column prop="product" label="商品" min-width="140"/>
        <el-table-column prop="warehouse" label="仓库"/><el-table-column prop="quantity" label="变动"/>
        <el-table-column label="入库成本" width="180"><template #default="{row}">
          <el-input-number v-if="pending.includes(row)||(row.kind==='SALE'&&row.quantity>0)" :controls="false" v-model="value[row.id]" :min="0" :precision="2" placeholder="每件成本"/>
          <span v-else>自动计算</span>
        </template></el-table-column>
      </el-table>
      <h3>当前分仓结存</h3>
      <el-table :data="data.stocks"><el-table-column prop="product" label="商品" min-width="180"/><el-table-column prop="warehouse" label="仓库"/><el-table-column prop="quantity" label="数量"/><el-table-column prop="average" label="单位成本" min-width="115"/><el-table-column label="存货金额" min-width="115"><template #default="{row}">{{amount(row.valuation)}}</template></el-table-column></el-table>
      <h3>期间成本明细（最近 500 行）</h3>
      <el-table :data="data.costs">
        <el-table-column label="库存业务单" min-width="210"><template #default="{row}">
          <router-link v-if="row.orderId" :to="{path:'/trade/settlements',query:{orderId:row.orderId,from:'cost'}}">{{row.business_no}}</router-link>
          <span v-else>{{row.business_no}}</span>
        </template></el-table-column>
        <el-table-column prop="product" label="商品" min-width="140"/><el-table-column prop="warehouse" label="仓库"/><el-table-column prop="quantity" label="变动"/>
        <el-table-column v-for="(label,key) in {cost:'成本',revenue:'销售额',profit:'毛利'}" :key="key" :label="label" align="right" min-width="110">
          <template #default="{row}">{{amount(row[key])}}</template>
        </el-table-column>
      </el-table>
    </template>
  </AccountingPage>
</template>
