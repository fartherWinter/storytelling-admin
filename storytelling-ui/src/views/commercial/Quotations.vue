<script setup lang="ts">
import {computed,onActivated,onDeactivated,reactive,ref} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {can} from '@/utils/permission'
import {money,time,trade,type Options} from '@/api/trade'
import {crm,contracts,get,post,useAction,future,csv,type Opportunity,type Quote,type Price,type Slice} from '@/api/commercial'
import './commercial.css'

const {saving,run}=useAction(),route=useRoute(),router=useRouter()
const root=crm+'/quotations',priceUrl=crm+'/prices'
const list=ref<Slice<Quote>>(),prices=ref<Price[]>([]),versions=ref<Quote[]>([]),options=ref<Options>()
const keyword=ref(''),tab=ref('quotes'),page=ref(1),editing=ref(''),history=ref(false)
const opportunities=ref<Opportunity[]>([]),signing=ref<Quote>(),priceHint=ref<number>()
const form=reactive({leadId:'',revision:0,customerId:undefined as number|undefined,productId:undefined as number|undefined,
  warehouseId:undefined as number|undefined,quantity:1,price:0,startsOn:'',endsOn:'',note:''})
const terms=reactive({id:'',deliveryOn:'',direct:false,plan:[] as {dueOn:string;amount:number}[]})
const balance=computed(()=>Math.round(((signing.value?.total||0)-terms.plan.reduce((n,p)=>n+(p.amount||0),0))*100)/100)
const active=computed(()=>tab.value==='quotes')
const editor=computed(()=>can('erp:quote:edit'))
const title=computed(()=>editing.value==='price'?'新增客户价':form.revision?`修订报价 · V${form.revision+1}`:'新建报价')
const printable=()=>window.print()
async function load(current=1){
  const args={keyword:keyword.value,current}
  if(active.value){list.value=await get<Slice<Quote>>(root,args);page.value=current}
  else prices.value=await get<Price[]>(priceUrl,args)
}
async function search(keyword=''){
  options.value=await trade.options('SALE',{keyword,partnerId:form.customerId,productId:form.productId})
}
async function find(keyword=''){
  opportunities.value=await get<Opportunity[]>(crm+'/opportunities',{keyword,leadId:form.leadId||undefined})
}
async function selectPrice(){
  const product=options.value?.products.find(o=>o.id===form.productId)
  priceHint.value=undefined
  if(!product)return
  form.price=product.salePrice
  if(!form.customerId||editing.value==='price')return
  const data=await get<Price[]>(priceUrl,{customerId:form.customerId,productId:form.productId})
  const found=data.find(p=>p.startsOn<=form.startsOn&&p.endsOn>=form.startsOn)
  if(found){priceHint.value=found.price;form.price=found.price}
}
function chooseLead(){
  form.customerId=opportunities.value.find(o=>o.id===form.leadId)?.customerId
  run(selectPrice)
}
async function start(row?:Quote,leadId=''){
  priceHint.value=undefined
  Object.assign(form,{leadId:row?.leadId||leadId,revision:row?.revision||0,customerId:row?.customerId,productId:row?.productId,
    warehouseId:row?.warehouseId,quantity:row?.quantity||1,price:row?.price||0,note:row?.note||''})
  await search()
  const today=options.value!.today
  form.startsOn=today;form.endsOn=future(today,30)
  if(!row&&active.value){
    await find()
    form.customerId=opportunities.value.find(o=>o.id===form.leadId)?.customerId
  }
  editing.value=active.value?'quote':'price'
}
function save(){
  run(async()=>{
    const {leadId,revision,customerId,productId,warehouseId,quantity,price,startsOn,endsOn,note}=form
    if(active.value)await post(root,{leadId,revision,productId,warehouseId,quantity,price,startsOn,endsOn,note})
    else await post(priceUrl,{customerId,productId,price,startsOn,endsOn})
    editing.value='';keyword.value=''
    await load()
  },active.value?'报价已保存':'客户价格已保存')
}
function sign(row:Quote){
  signing.value=row
  const today=list.value!.today
  Object.assign(terms,{id:crypto.randomUUID(),deliveryOn:future(today,7),direct:false,plan:[{dueOn:future(today,30),amount:row.total}]})
}
function confirm(){
  const q=signing.value
  if(!q)return
  run(async()=>{
    const response=await post<{contractNo:string;order?:{id:string}}>(contracts,{...terms,leadId:q.leadId,revision:q.revision})
    signing.value=undefined
    await router.push(response.order?{path:'/trade/sales',query:{orderId:response.order.id}}:
      {path:'/trade/contracts',query:{keyword:response.contractNo}})
  },'合同已签订')
}
function inspect(item:Quote){
  run(async()=>{versions.value=await get<Quote[]>(root+'/'+item.leadId);history.value=true})
}
function download(){
  csv('报价历史',[['客户','版本','商品','仓库','数量','单价','合计','生效日','到期日','备注'],
    ...versions.value.map(v=>[v.customerName,v.revision,v.productName,v.warehouseName,v.quantity,v.price,v.total,v.startsOn,v.endsOn,v.note])])
}
onActivated(()=>run(async()=>{
  const lead=String(route.query.leadId||'')
  if(lead)tab.value='quotes'
  await load(page.value)
  if(lead&&editor.value){await start(undefined,lead);await router.replace('/crm/quotations')}
}))
onDeactivated(()=>{editing.value='';history.value=false;signing.value=undefined})
</script>

<template>
  <section class="page commercial" data-testid="commercial-quotes">
    <header class="page-header"><h2>报价与价目表</h2>
      <el-button v-if="editor" type="primary" :loading="saving" @click="run(()=>start())">{{active?'新建报价':'新增客户价'}}</el-button>
    </header>
    <el-tabs v-model="tab" @tab-change="keyword='';run(()=>load())">
      <el-tab-pane label="销售报价" name="quotes"/><el-tab-pane label="客户价目表" name="prices"/>
    </el-tabs>
    <form class="toolbar" @submit.prevent="run(()=>load())">
      <el-input v-model="keyword" placeholder="客户名称、商品名称或编码" clearable @clear="run(()=>load())"/>
      <el-button native-type="submit">查询</el-button>
      <span v-if="!active" class="muted">优先显示生效价格，最多显示 100 条。</span>
    </form>
    <el-table :key="tab" :data="active?list?.records||[]:prices" empty-text="没有匹配的报价">
      <el-table-column label="客户" min-width="165"><template #default="{row}">
        {{row.customerName}}<span v-if="active" class="commercial-secondary">V{{row.revision}} · {{time(row.createdAt)}}</span>
      </template></el-table-column>
      <el-table-column label="商品" min-width="145"><template #default="{row}">
        {{row.productName}}<span v-if="active" class="commercial-secondary">{{row.warehouseName}} · {{row.quantity}} 件</span>
      </template></el-table-column>
      <el-table-column label="单价" align="right" min-width="95"><template #default="{row}">{{money(row.price)}}</template></el-table-column>
      <el-table-column v-if="active" label="金额" align="right" min-width="115"><template #default="{row}">{{money(row.total)}}</template></el-table-column>
      <el-table-column label="有效期（含首尾）" min-width="190"><template #default="{row}">
        {{row.startsOn}} 至 {{row.endsOn}}<span class="commercial-secondary" :class="{'commercial-good':row.valid}">
          {{row.stage==='WON'?'已签约':row.stage==='LOST'?'已关闭':row.valid?'生效中':'不在有效期内'}}
        </span>
      </template></el-table-column>
      <el-table-column v-if="active" label="操作" fixed="right" width="158"><template #default="{row}">
        <el-button link type="primary" @click="inspect(row)">历史</el-button>
        <template v-if="row.stage==='QUOTED'&&(row.ownerId===list?.me||can('*:*:*'))">
          <el-button v-if="editor" link type="primary" @click="run(()=>start(row))">修订</el-button>
          <el-button v-if="row.valid&&can('erp:contract:edit')" link type="primary" @click="sign(row)">签约</el-button>
        </template>
      </template></el-table-column>
    </el-table>
    <el-pagination v-if="active" hide-on-single-page layout="prev,pager,next" :page-size="20" :total="list?.total||0"
                   :current-page="page" @current-change="(n:number)=>run(()=>load(n))"/>
    <el-dialog :model-value="!!editing" :title="title" width="580px" class="commercial-sheet" @close="editing=''">
      <el-form label-position="top">
        <el-form-item v-if="editing==='price'" label="客户" required>
          <el-select v-model="form.customerId" filterable remote :remote-method="search" placeholder="输入名称查找客户">
            <el-option v-for="p in options?.partners" :key="p.id" :value="p.id" :label="p.name+' · '+p.code"/>
          </el-select>
        </el-form-item>
        <el-form-item v-else-if="!form.revision" label="未报价商机" required>
          <el-select v-model="form.leadId" filterable remote :remote-method="find" placeholder="选择已转换商机" @change="chooseLead">
            <el-option v-for="l in opportunities" :key="l.id" :value="l.id" :label="l.customerName+' · '+l.contact"/>
          </el-select>
          <router-link v-if="!opportunities.length&&can('erp:crm:list')" to="/crm/leads">前往线索与商机</router-link>
        </el-form-item>
        <el-form-item label="商品" required>
          <el-select v-model="form.productId" filterable remote :remote-method="search" placeholder="输入名称或编码" @change="run(selectPrice)">
            <el-option v-for="p in options?.products" :key="p.id" :value="p.id" :label="p.name+' · '+p.code"/>
          </el-select>
        </el-form-item>
        <div v-if="active" class="commercial-fields">
          <el-form-item label="发货仓" required>
            <el-select v-model="form.warehouseId"><el-option v-for="w in options?.warehouses" :key="w.id" :value="w.id" :label="w.name"/></el-select>
          </el-form-item>
          <el-form-item label="数量" required><el-input-number v-model="form.quantity" :min="1" :precision="0"/></el-form-item>
        </div>
        <div class="commercial-fields">
          <el-form-item label="生效日" required><el-date-picker v-model="form.startsOn" value-format="YYYY-MM-DD" @change="run(selectPrice)"/></el-form-item>
          <el-form-item label="到期日" required><el-date-picker v-model="form.endsOn" value-format="YYYY-MM-DD"/></el-form-item>
        </div>
        <div class="commercial-fields">
          <el-form-item label="单价（元）" required><el-input-number v-model="form.price" :precision="2" :min="0" :controls="false"/></el-form-item>
          <div v-if="active" class="commercial-right"><span class="commercial-secondary">报价合计</span><h3>{{money(form.price*form.quantity)}}</h3></div>
        </div>
        <span v-if="active&&priceHint!=null" class="commercial-secondary">客户协议价 {{money(priceHint)}}，可按本次谈判调整。</span>
        <el-form-item v-if="active" label="报价说明"><el-input v-model="form.note" maxlength="300" type="textarea"/></el-form-item>
      </el-form>
      <template #footer><el-button @click="editing=''">取消</el-button><el-button type="primary" :loading="saving" @click="save">保存</el-button></template>
    </el-dialog>
    <el-dialog :model-value="!!signing" title="签订销售合同" width="580px" class="commercial-sheet" @close="signing=undefined">
      <template v-if="signing">
        <p>{{signing.customerName}} · {{signing.productName}} × {{signing.quantity}} · V{{signing.revision}}</p>
        <el-form label-position="top">
          <el-form-item label="合同交付日"><el-date-picker v-model="terms.deliveryOn" value-format="YYYY-MM-DD"/></el-form-item>
        </el-form>
        <h3>回款计划 · {{money(signing.total)}}</h3>
        <div v-for="(part,index) in terms.plan" :key="index" class="commercial-term">
          <el-date-picker v-model="part.dueOn" value-format="YYYY-MM-DD" placeholder="回款日期"/>
          <el-input-number v-model="part.amount" :precision="2" :min="0" :controls="false" aria-label="计划回款金额"/>
          <el-button :disabled="terms.plan.length===1" @click="terms.plan.splice(index,1)">移除</el-button>
        </div>
        <div class="commercial-cells"><el-button link type="primary" @click="terms.plan.push({dueOn:'',amount:Math.max(0,balance)})">＋ 添加一期</el-button>
          <span class="commercial-right" :class="{'commercial-late':balance!==0}">待分配 {{money(balance)}}</span>
        </div>
        <p><el-checkbox v-model="terms.direct" v-if="can('erp:trade:edit')">签约后立即生成整单销售草稿</el-checkbox></p>
      </template>
      <template #footer><el-button @click="signing=undefined">取消</el-button>
        <el-button type="primary" :disabled="balance!==0" :loading="saving" @click="confirm">确认签约</el-button></template>
    </el-dialog>
    <el-drawer v-model="history" title="历史报价" class="commercial-sheet" size="550px">
      <section v-if="history" class="commercial-print">
        <h3>{{versions[0]?.customerName}}</h3>
        <article v-for="v in versions" :key="v.revision" class="commercial-block">
          <div class="commercial-cells"><b>V{{v.revision}} · {{v.productName}}</b><b>{{money(v.total)}}</b></div>
          <p>{{v.warehouseName}} · {{v.quantity}} × {{money(v.price)}}</p>
          <p class="muted">{{v.startsOn}} 至 {{v.endsOn}} · {{time(v.createdAt)}} 保存</p>
          <p v-if="v.note">{{v.note}}</p>
        </article>
      </section>
      <template #footer><el-button @click="printable">打印</el-button><el-button type="primary" @click="download">导出 CSV</el-button></template>
    </el-drawer>
  </section>
</template>
