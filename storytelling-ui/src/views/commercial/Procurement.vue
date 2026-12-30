<script setup lang="ts">
import {computed,onActivated,onDeactivated,reactive,ref} from 'vue'
import {useRouter} from 'vue-router'
import {can} from '@/utils/permission'
import {trade,money,type PurchaseRequest,type Choice} from '@/api/trade'
import {procurement,get,post,future,punctual,useAction,csv,type Rfq,type Slice,type Comparison} from '@/api/commercial'
import Awards from './Awards.vue'
import './commercial.css'

const router=useRouter(),{saving,run}=useAction(),root=procurement+'/rfqs'
const keyword=ref(''),page=ref(1),list=ref<Slice<Rfq>>(),row=ref<Rfq>(),detail=ref<Comparison>()
const creating=ref(false),requests=ref<PurchaseRequest[]>([]),picked=ref<PurchaseRequest[]>([])
const suppliers=ref<Choice[]>([]),neededOn=ref(''),dueOn=ref(''),reason=ref(''),id=ref('')
const bid=reactive({supplierId:undefined as number|undefined,price:undefined as number|undefined,taxRate:13,deliveryOn:'',note:''})
const split=ref<Record<number,number>>({})
const requested=computed(()=>picked.value.reduce((n,r)=>n+r.quantity,0))
const assigned=computed(()=>Object.values(split.value).reduce((n,q)=>n+(q||0),0))
const total=computed(()=>(detail.value?.bids||[]).reduce((n,b)=>n+Math.round(b.price*100)*(split.value[b.supplierId]||0),0)/100)
const mutable=computed(()=>row.value&&!row.value.cancelled&&row.value.remaining>0&&can('erp:rfq:edit')&&
  (row.value.ownerId===list.value?.me||can('*:*:*')))
async function load(current=1){
  list.value=await get<Slice<Rfq>>(root,{keyword:keyword.value,current})
  page.value=current
}
function start(){
  run(async()=>{
    requests.value=await trade.requests()
    picked.value=[];id.value=crypto.randomUUID()
    neededOn.value=future(list.value!.today,7)
    creating.value=true
  })
}
async function options(keyword=''){
  const info=await trade.options('PURCHASE',{keyword,partnerId:bid.supplierId})
  suppliers.value=info.partners||[]
}
async function inspect(item:Rfq){
  detail.value=await get<Comparison>(root+'/'+item.id)
  row.value=item
  reason.value=''
  dueOn.value=future(item.neededOn,30)
  split.value={}
  Object.assign(bid,{supplierId:undefined,price:undefined,taxRate:13,deliveryOn:item.neededOn,note:''})
  if(mutable.value)await options()
}
function create(){
  run(async()=>{
    const data=await post<{rfqNo:string}>(root,{id:id.value,requestIds:picked.value.map(i=>i.id),neededOn:neededOn.value})
    keyword.value=data.rfqNo;creating.value=false
    await load()
    if(list.value?.records[0])await inspect(list.value.records[0])
  },'已生成询价单')
}
function action(type:'bids'|'award'|'cancel'){
  const current=row.value
  if(!current)return
  const lines=Object.entries(split.value).filter(([,q])=>q>0).map(([supplierId,quantity])=>({supplierId:Number(supplierId),quantity}))
  run(async()=>{
    await post(`${root}/${current.id}/${type}`,type==='bids'?bid:type==='award'?{reason:reason.value,dueOn:dueOn.value,lines}:{})
    await load(page.value)
    const item=list.value?.records.find(i=>i.id===current.id)
    if(item&&type!=='cancel')await inspect(item)
    else row.value=undefined
  },type==='bids'?'报价已登记':type==='award'?'定标完成，已生成采购草稿':'询价已撤销，需求已释放')
}
function download(){
  if(!detail.value||!row.value)return
  csv(row.value.rfqNo,[['询价单','商品','仓库','数量','需求交期'],
    [row.value.rfqNo,row.value.productName,row.value.warehouseName,row.value.quantity,row.value.neededOn],[],
    ['供应商','含税价','税率 %','不含税价','交期','历史准时率','备注'],
    ...detail.value.bids.map(b=>[b.supplierName,b.price,b.taxRate,b.netPrice,b.deliveryOn,punctual(b),b.note]),[],
    ['合同号','采购单','供应商','数量','含税金额','定标原因'],
    ...detail.value.awards.map(a=>[a.contractNo,a.orderNo,a.supplierName,a.quantity,a.total,a.reason])])
}
onActivated(()=>run(()=>load(page.value)))
onDeactivated(()=>{row.value=undefined;creating.value=false})
</script>

<template>
  <section class="page commercial" data-testid="commercial-procurement">
    <header class="page-header"><h2>询价与定标</h2>
      <div class="commercial-cells">
        <el-button @click="router.push('/procurement/performance')">供应商绩效</el-button>
        <el-button v-if="can('erp:rfq:edit')" type="primary" :loading="saving" @click="start">从采购需求询价</el-button>
      </div>
    </header>
    <form class="toolbar" @submit.prevent="run(()=>load())">
      <el-input v-model="keyword" placeholder="询价单号、商品名称或编码" clearable @clear="run(()=>load())"/>
      <el-button native-type="submit">查询</el-button>
      <router-link v-if="can('erp:purchase:list')" to="/trade/purchases?state=REQUEST">查看待转单需求</router-link>
    </form>
    <el-table :data="list?.records||[]" empty-text="暂无匹配询价单">
      <el-table-column label="询价单" min-width="190"><template #default="{row:item}">
        <el-button link type="primary" @click="run(()=>inspect(item))">{{item.rfqNo}}</el-button>
        <span class="commercial-secondary">{{item.warehouseName}} · 交期 {{item.neededOn}}</span>
      </template></el-table-column>
      <el-table-column prop="productName" label="商品" min-width="140"/>
      <el-table-column prop="quantity" label="申请量" min-width="90" align="right"/>
      <el-table-column prop="bids" label="报价家数" min-width="95" align="right"/>
      <el-table-column label="状态" min-width="125"><template #default="{row:item}">
        <span class="status-chip" :class="{'commercial-good':!item.remaining}">
          {{item.cancelled?'已撤销':!item.remaining?'已定标':!item.bids?'待报价':`待分配 ${item.remaining}`}}
        </span>
      </template></el-table-column>
      <el-table-column width="108" label="操作" fixed="right"><template #default="{row:item}">
        <el-button link type="primary" @click="run(()=>inspect(item))">{{item.cancelled?'详情':item.remaining?'比价与定标':'查看合同'}}</el-button>
      </template></el-table-column>
    </el-table>
    <el-pagination hide-on-single-page layout="prev,pager,next" :page-size="20" :total="list?.total||0"
                   :current-page="page" @current-change="(n:number)=>run(()=>load(n))"/>
    <el-dialog v-model="creating" title="合并采购需求" width="680px" class="commercial-sheet" destroy-on-close>
      <p class="muted">选中相同商品、同一收货仓的需求。询价期间，原需求不可直接转单。</p>
      <el-table :data="requests" max-height="310" @selection-change="(rows:PurchaseRequest[])=>picked=rows" empty-text="暂无待转采购需求">
        <el-table-column type="selection" width="44"/>
        <el-table-column label="商品" min-width="155"><template #default="{row:item}">
          {{item.productName}}<span class="commercial-secondary">{{item.productCode}}</span>
        </template></el-table-column>
        <el-table-column prop="warehouseName" label="仓库" width="100"/>
        <el-table-column prop="quantity" label="数量" width="80"/>
        <el-table-column prop="reason" label="原因" min-width="120"/>
      </el-table>
      <h3>需求交期 · 已选 {{picked.length}} 项，共 {{requested}} 件</h3>
      <el-date-picker v-model="neededOn" value-format="YYYY-MM-DD"/>
      <template #footer><el-button @click="creating=false">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="!picked.length||!neededOn" @click="create">生成询价单</el-button></template>
    </el-dialog>
    <el-drawer :model-value="!!row" :title="row?.rfqNo" size="770px" class="commercial-sheet" @close="row=undefined">
      <template v-if="row&&detail">
        <div class="commercial-summary">
          <div>商品<b>{{row.productName}}</b></div><div>收货仓<b>{{row.warehouseName}}</b></div>
          <div>申请数量<b>{{row.quantity}}</b></div><div>需求交期<b>{{row.neededOn}}</b></div>
        </div>
        <el-collapse v-if="detail.requests.length"><el-collapse-item :title="`来源需求 · ${detail.requests.length} 项`">
          <p v-for="r in detail.requests" :key="r.id">{{r.owner}} · {{r.quantity}} 件 · {{r.reason}}</p>
        </el-collapse-item></el-collapse>
        <template v-if="mutable">
          <h3>登记供应商报价</h3>
          <el-form label-position="top">
            <div class="commercial-fields">
              <el-form-item label="供应商">
                <el-select v-model="bid.supplierId" filterable remote :remote-method="options" placeholder="搜索供应商">
                  <el-option v-for="s in suppliers" :key="s.id" :value="s.id" :label="s.name+' · '+s.code"
                             :disabled="detail.bids.some(b=>b.supplierId===s.id)"/>
                </el-select>
              </el-form-item>
              <el-form-item label="交付日期"><el-date-picker v-model="bid.deliveryOn" value-format="YYYY-MM-DD"/></el-form-item>
              <el-form-item label="含税单价（元）"><el-input-number v-model="bid.price" :min="0" :precision="2" :controls="false"/></el-form-item>
              <el-form-item label="税率（%）"><el-input-number v-model="bid.taxRate" :min="0" :max="100" :precision="2" :controls="false"/></el-form-item>
            </div>
            <el-form-item label="报价说明"><el-input v-model="bid.note" maxlength="300" placeholder="可填写产能或运费约定"/></el-form-item>
            <el-button :loading="saving" :disabled="!bid.supplierId||bid.price==null" @click="action('bids')">添加报价</el-button>
          </el-form>
        </template>
        <h3>比价 · {{detail.bids.length}} 家</h3>
        <p v-if="!detail.bids.length" class="muted">暂无供应商报价</p>
        <article v-for="offer in detail.bids" :key="offer.supplierId" class="commercial-block">
          <div class="commercial-cells">
            <b>{{offer.supplierName}}</b><b>{{money(offer.price)}} 含税</b>
            <span :class="{'commercial-late':offer.deliveryOn>row.neededOn}">{{offer.deliveryOn}} {{offer.deliveryOn>row.neededOn?'晚于需求':''}}</span>
            <span>准时率 {{punctual(offer)}}</span>
          </div>
          <span class="commercial-secondary">不含税 {{money(offer.netPrice)}} · 税率 {{offer.taxRate}}%　{{offer.note}}</span>
          <div v-if="mutable" class="commercial-cells">
            <label>分配数量</label>
            <el-input-number v-model="split[offer.supplierId]" :min="0" :max="row.remaining" :precision="0" :aria-label="offer.supplierName+'分配数量'" placeholder="0"/>
            <b>{{money((split[offer.supplierId]||0)*offer.price)}}</b>
          </div>
        </article>
        <template v-if="mutable&&detail.bids.length">
          <h3>分配 {{assigned}} / {{row.remaining}} · 含税总额 {{money(total)}}</h3>
          <el-form label-position="top">
            <el-form-item label="付款到期日"><el-date-picker v-model="dueOn" value-format="YYYY-MM-DD"/></el-form-item>
            <el-form-item label="定标原因" required><el-input v-model="reason" type="textarea" maxlength="300"/></el-form-item>
          </el-form>
          <el-button type="primary" :loading="saving" :disabled="assigned!==row.remaining||!reason.trim()||!dueOn" @click="action('award')">定标并生成采购草稿</el-button>
        </template>
        <h3 v-if="detail.awards.length">采购合同</h3>
        <Awards v-if="detail.awards.length" :items="detail.awards"/>
      </template>
      <template #footer>
        <el-popconfirm v-if="mutable&&!detail?.awards.length" title="撤销询价并释放采购需求？" @confirm="action('cancel')">
          <template #reference><el-button>撤销询价</el-button></template>
        </el-popconfirm>
        <el-button type="primary" @click="download">导出比价表</el-button>
      </template>
    </el-drawer>
  </section>
</template>
