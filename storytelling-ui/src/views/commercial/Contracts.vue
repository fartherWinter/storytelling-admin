<script setup lang="ts">
import {computed,onActivated,onDeactivated,ref} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {can} from '@/utils/permission'
import {money,names} from '@/api/trade'
import {contracts,get,post,useAction,csv,type Contract,type Terms,type Slice} from '@/api/commercial'
import './commercial.css'

const route=useRoute(),router=useRouter(),{saving,run}=useAction()
const list=ref<Slice<Contract>>(),selected=ref<Contract>(),details=ref<Terms>()
const keyword=ref(''),page=ref(1),quantity=ref(1),limit=ref<number>(),releaseId=ref('')
const credit=computed(()=>details.value?.credit)
const available=computed(()=>{
  const c=credit.value
  return !c||c.creditLimit==null?undefined:c.creditLimit-c.committed-c.pending-c.outstanding
})
const print=()=>window.print()
async function load(current=1){
  list.value=await get<Slice<Contract>>(contracts,{keyword:keyword.value,current})
  page.value=current
}
async function inspect(item:Contract){
  details.value=await get<Terms>(contracts+'/'+item.id)
  selected.value=item
  quantity.value=item.remaining
  limit.value=details.value.credit.creditLimit??undefined
  releaseId.value=crypto.randomUUID()
}
function updateLimit(){
  const item=selected.value
  if(!item)return
  run(async()=>{
    await post('/erp/trade/credit/'+item.customerId,{amount:limit.value})
    await inspect(item)
  },'信用额度已更新')
}
function release(){
  const item=selected.value
  if(!item)return
  run(async()=>{
    await post(`${contracts}/${item.id}/orders`,{id:releaseId.value,quantity:quantity.value})
    await load(page.value)
    const fresh=list.value?.records.find(x=>x.id===item.id)
    if(fresh)await inspect(fresh)
    else selected.value=undefined
  },'销售草稿已生成，可打开单据提审')
}
function download(){
  const c=selected.value,d=details.value
  if(!c||!d)return
  csv(c.contractNo,[['合同号','客户','报价版本','商品','数量','单价','金额','合同交期'],
    [c.contractNo,c.customerName,c.revision,c.productName,c.quantity,c.price,c.total,c.deliveryOn],[],
    ['回款日期','计划金额','已回款','待回款'],...d.plan.map(p=>[p.dueOn,p.amount,p.received,(p.amount-p.received).toFixed(2)]),[],
    ['销售单号','数量','状态','金额','净履约','净收款'],...d.orders.map(o=>[o.orderNo,o.quantity,names[o.state],o.total,o.posted,o.settled])])
}
onActivated(()=>run(async()=>{
  keyword.value=String(route.query.keyword||'')
  await load()
  if(keyword.value&&list.value?.records.length===1)await inspect(list.value.records[0])
}))
onDeactivated(()=>{selected.value=undefined})
</script>

<template>
  <section class="page commercial" data-testid="commercial-contracts">
    <header class="page-header"><h2>销售合同</h2>
      <el-button v-if="can('erp:quote:list')" @click="router.push('/crm/quotations')">查看报价</el-button>
    </header>
    <form class="toolbar" @submit.prevent="run(()=>load())">
      <el-input v-model="keyword" placeholder="搜索合同号、客户或商品" clearable @clear="run(()=>load())"/>
      <el-button native-type="submit">查询</el-button>
    </form>
    <el-table :data="list?.records||[]" empty-text="暂无匹配合同">
      <el-table-column label="合同 / 客户" min-width="195"><template #default="{row}">
        <el-button type="primary" link @click="run(()=>inspect(row))">{{row.contractNo}}</el-button>
        <span class="commercial-secondary">{{row.customerName}}</span>
      </template></el-table-column>
      <el-table-column label="商品 / 交期" min-width="140"><template #default="{row}">
        {{row.productName}}<span class="commercial-secondary">{{row.deliveryOn}}</span>
      </template></el-table-column>
      <el-table-column label="已转单 / 总数" min-width="118"><template #default="{row}">
        {{row.quantity-row.remaining}} / {{row.quantity}}
        <el-progress :percentage="Math.round((row.quantity-row.remaining)*100/row.quantity)" :show-text="false" :stroke-width="4"/>
      </template></el-table-column>
      <el-table-column label="合同金额" align="right" min-width="115"><template #default="{row}">{{money(row.total)}}</template></el-table-column>
      <el-table-column label="净履约" align="right" min-width="110"><template #default="{row}">{{money(row.posted)}}</template></el-table-column>
      <el-table-column label="已回款" align="right" min-width="126"><template #default="{row}">
        {{money(row.settled)}}<span v-if="row.overdue>0" class="commercial-secondary commercial-late">计划逾期 {{money(row.overdue)}}</span>
      </template></el-table-column>
      <el-table-column label="操作" width="86" fixed="right"><template #default="{row}">
        <el-button link type="primary" @click="run(()=>inspect(row))">履约</el-button>
      </template></el-table-column>
    </el-table>
    <el-pagination hide-on-single-page layout="prev,pager,next" :page-size="20" :current-page="page"
                   :total="list?.total||0" @current-change="(n:number)=>run(()=>load(n))"/>
    <el-drawer :model-value="!!selected" :title="selected?.contractNo" class="commercial-sheet" size="700px" @close="selected=undefined">
      <template v-if="selected&&details&&credit">
        <div class="commercial-print">
          <h3>{{selected.customerName}} · {{selected.contractNo}}</h3>
          <p>{{selected.productName}} × {{selected.quantity}} · 单价 {{money(selected.price)}} · 报价 V{{selected.revision}} · 交付 {{selected.deliveryOn}}</p>
          <div class="commercial-summary">
            <div>合同金额<b>{{money(selected.total)}}</b></div><div>可转数量<b>{{selected.remaining}}</b></div>
            <div>已发 / 退货<b>{{selected.delivered}} / {{selected.returned}}</b></div><div>净回款<b>{{money(selected.settled)}}</b></div>
          </div>
          <h3>回款计划</h3>
          <span class="commercial-secondary">按计划日期依次分配实际净收款。财务应收仍按实际发货及退货计算。</span>
          <div class="commercial-block" v-for="part in details.plan" :key="part.dueOn">
            <div class="commercial-cells">
              <b>{{part.dueOn}}</b><span>已收 {{money(part.received)}} / {{money(part.amount)}}</span>
              <span :class="{'commercial-late':part.overdue&&part.amount>part.received}">
                {{part.received===part.amount?'已达成':(part.overdue?'逾期 ':'待收 ')+money(part.amount-part.received)}}
              </span>
            </div>
          </div>
          <h3>关联销售单</h3>
          <p v-if="!details.orders.length" class="muted">尚未转单</p>
          <div v-for="order in details.orders" :key="order.id" class="commercial-block">
            <div class="commercial-cells">
              <router-link v-if="can('erp:sales:list')" :to="{path:'/trade/sales',query:{orderId:order.id}}">{{order.orderNo}}</router-link>
              <b v-else>{{order.orderNo}}</b>
              <span>{{names[order.state]}} · {{order.quantity}} 件</span><b>{{money(order.total)}}</b>
            </div>
            <span class="commercial-secondary">净履约 {{money(order.posted)}} · 净收款 {{money(order.settled)}}</span>
          </div>
        </div>
        <h3>客户信用</h3>
        <div class="commercial-summary">
          <div>未结账款<b>{{money(credit.outstanding)}}</b></div>
          <div>已审待发<b>{{money(credit.committed)}}</b></div>
          <div>在审占用<b>{{money(credit.pending)}}</b></div>
          <div>可用 / 总额度<b>{{available==null?'未设限':money(available)+' / '+money(credit.creditLimit!)}}</b></div>
        </div>
        <div v-if="can('erp:contract:credit')" class="commercial-cells">
          <el-input-number v-model="limit" :min="0" :precision="2" :controls="false" placeholder="总额度（元）"/>
          <el-button :loading="saving" :disabled="limit==null" @click="updateLimit">调整信用额度</el-button>
        </div>
        <template v-if="can('erp:contract:edit')&&can('erp:trade:edit')&&selected.remaining>0&&(selected.ownerId===list?.me||can('*:*:*'))">
          <h3>分批转销售单</h3>
          <div class="commercial-cells">
            <el-input-number v-model="quantity" :precision="0" :min="1" :max="selected.remaining" aria-label="本次转单数量"/>
            <span>{{money(quantity*selected.price)}}</span>
            <el-button type="primary" :loading="saving" @click="release">生成销售草稿</el-button>
          </div>
        </template>
      </template>
      <template #footer><el-button @click="print">打印合同</el-button><el-button type="primary" @click="download">导出 CSV</el-button></template>
    </el-drawer>
  </section>
</template>
