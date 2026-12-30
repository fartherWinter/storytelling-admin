<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { trade, tradeUrl, orderUrl, money, type Kind, type Detail, type Choice, type Order } from '@/api/trade'

type Seed = { productId?:number; warehouseId?:number; quantity?:number; reason?:string; requestId?:string; partnerId?:number }
type Input = { productId?:number; warehouseId?:number; quantity:number; price:number }
const props=defineProps<{kind:Kind; request:boolean; seed:Seed; detail?:Detail}>()
const emit=defineEmits<{cancel:[]; saved:[id?:string]}>()
const purchase=props.kind==='PURCHASE'
const old=props.detail?.order
const title=props.request?'发起采购需求':`${old?'修订':'新建'}${purchase?'采购':'销售'}单`
const partner=purchase?'供应商':'客户'
const id=old?.id ?? crypto.randomUUID()
const lines=ref<Input[]>(props.detail?.lines.map(l=>({productId:l.productId,warehouseId:l.warehouseId,price:l.price,quantity:l.quantity}))
  ?? [{productId:props.seed.productId,warehouseId:props.seed.warehouseId,price:0,quantity:props.seed.quantity??1}])
const form=reactive({partnerId:old?.partnerId??props.seed.partnerId, deliveryOn:old?.deliveryOn??'',dueOn:old?.dueOn??'',
  reason:old?.reason??props.seed.reason??''})
const products=ref<Choice[]>([]), partners=ref<Choice[]>([]), warehouses=ref<{id:number;name:string}[]>([])
const busy=ref(false), finding=ref(false), problem=ref('')
const total=computed(()=>lines.value.reduce((n,l)=>n+Math.round((l.price||0)*100)*(l.quantity||0),0)/100)
let version=0, initialized=false
async function search(keyword='',mode='all'){
  const ticket=++version
  finding.value=true
  try {
    const options=await trade.options(props.kind,{keyword,productId:props.seed.productId,partnerId:form.partnerId})
    if(ticket!==version)return
    if(mode!=='partner'||!initialized){
      const keep=products.value.filter(p=>lines.value.some(l=>l.productId===p.id) && !options.products.some(o=>o.id===p.id))
      products.value=[...options.products,...keep]
    }
    if(mode!=='product'||!initialized)partners.value=options.partners||[]
    warehouses.value=options.warehouses
    if(!form.deliveryOn) form.deliveryOn=options.today
    if(!form.dueOn) form.dueOn=form.deliveryOn
    if(!initialized && !old)price(lines.value[0])
    initialized=true
    problem.value=''
  }catch{problem.value='基础资料加载失败，请重试。'}finally{if(ticket===version)finding.value=false}
}
function price(line:Input) {
  const product=products.value.find(p=>p.id===line.productId)
  if(product)line.price=purchase?product.purchasePrice:product.salePrice
}
onMounted(async()=>{
  await search()
  for(const l of props.detail?.lines??[]){
    if(!products.value.some(p=>p.id===l.productId))
      products.value.push({ id:l.productId,name:l.productName,code:l.productCode,purchasePrice:l.price,salePrice:l.price })
  }
})
async function save(){
  if(busy.value)return
  if(lines.value.some(l=>!l.productId||!l.warehouseId||!Number.isInteger(l.quantity)||l.quantity<=0||
    (!props.request && (!Number.isFinite(l.price)||l.price<0))))return ElMessage.warning('请完整填写商品、仓库、数量和单价')
  if(props.request && !form.reason.trim())return ElMessage.warning('请填写采购原因')
  if(!props.request && (!form.partnerId||!form.deliveryOn||!form.dueOn||form.dueOn<form.deliveryOn))
    return ElMessage.warning(`请选择${partner}和交付日期，到期日不能早于交付日`)
  busy.value=true
  try{
    if(props.request){
      await trade.post(`${tradeUrl}/requests`,{id,productId:lines.value[0].productId,warehouseId:lines.value[0].warehouseId,
        quantity:lines.value[0].quantity,reason:form.reason})
      ElMessage.success('采购需求已发给业务员')
      emit('saved')
    }else{
      const saved=await trade.post<Order>(orderUrl(props.kind),{id,revision:old?.revision??0,...form,lines:lines.value,requestId:props.seed.requestId})
      ElMessage.success('草稿已保存，可核对后提交审核')
      emit('saved',saved.id)
    }
  }catch{problem.value='保存未完成。请核对填写内容；网络中断可在此重试。'}finally{busy.value=false}
}
</script>
<template>
  <el-dialog :model-value="true" :title="title" :width="request?'min(560px,96vw)':'min(920px,96vw)'" :close-on-click-modal="false"
             :show-close="!busy" :close-on-press-escape="!busy" append-to-body @close="emit('cancel')">
    <el-form label-position="top" :disabled="busy" @submit.prevent="save">
      <section v-if="!request" class="order-head">
        <el-form-item :label="partner" required>
          <el-select v-model="form.partnerId" filterable remote :remote-method="(v:string)=>search(v,'partner')" :loading="finding"
                     :placeholder="`按${partner}名称或编码搜索`" data-testid="trade-partner" @focus="search('','partner')">
            <el-option v-for="p in partners" :key="p.id" :value="p.id" :label="`${p.name} · ${p.code}`"/>
          </el-select>
        </el-form-item>
        <el-form-item :label="purchase?'计划到货日':'计划发货日'" required>
          <el-date-picker v-model="form.deliveryOn" style="width:100%" value-format="YYYY-MM-DD"
                          @change="form.dueOn = form.deliveryOn > form.dueOn ? form.deliveryOn : form.dueOn"/>
        </el-form-item>
        <el-form-item :label="purchase?'付款到期日':'收款到期日'" required>
          <el-date-picker v-model="form.dueOn" style="width:100%" value-format="YYYY-MM-DD"/>
        </el-form-item>
      </section>
      <section v-for="(line,i) in lines" :key="i" class="line" :class="{request}">
        <el-form-item :label="request?'商品':`商品 ${i+1}`" required>
          <el-select v-model="line.productId" filterable remote :remote-method="(v:string)=>search(v,'product')" :loading="finding"
                     @change="price(line)" @focus="search('','product')" placeholder="商品编码或名称" data-testid="trade-product">
            <el-option v-for="p in products" :key="p.id" :value="p.id" :label="`${p.name} · ${p.code}`"/>
          </el-select>
        </el-form-item>
        <el-form-item label="仓库" required>
          <el-select v-model="line.warehouseId" placeholder="选择仓库" data-testid="trade-warehouse">
            <el-option v-for="w in warehouses" :key="w.id" :value="w.id" :label="w.name"/>
          </el-select>
        </el-form-item>
        <el-form-item label="数量" required>
          <el-input-number v-model="line.quantity" :min="1" :max="2147483647" :precision="0" :controls="false" data-testid="trade-qty"/>
        </el-form-item>
        <el-form-item v-if="!request" label="单价（元）" required>
          <el-input-number v-model="line.price" :min="0" :precision="2" :controls="false" data-testid="trade-price"/>
        </el-form-item>
        <el-form-item v-if="!request" label="小计"><span class="numeric">{{ money((line.quantity||0)*(line.price||0)) }}</span></el-form-item>
        <el-button v-if="!request" link type="danger" :disabled="lines.length===1" @click="lines.splice(i,1)">移除</el-button>
      </section>
      <div v-if="!request" class="order-total">
        <el-button :disabled="lines.length>=50" @click="lines.push({quantity:1,price:0})">添加明细</el-button>
        <strong>合计 {{money(total)}}</strong>
      </div>
      <el-form-item :label="request?'采购原因':'备注'" :required="request">
        <el-input v-model.trim="form.reason" type="textarea" :maxlength="request?200:500" :placeholder="request?'说明补货原因和希望到货的时间':'填写交付要求、联系人等信息'" show-word-limit/>
      </el-form-item>
      <p v-if="problem" role="alert">{{problem}} <el-button link type="primary" @click="search()">重载资料</el-button></p>
    </el-form>
    <template #footer>
      <el-button :disabled="busy" @click="emit('cancel')">取消</el-button>
      <el-button type="primary" :loading="busy" @click="save">{{request?'提交需求':'保存草稿'}}</el-button>
    </template>
  </el-dialog>
</template>
<style scoped>
.line,.order-head{display:grid;gap:12px;align-items:center;grid-template-columns:minmax(180px,2fr) minmax(100px,1fr) 92px 114px minmax(100px,auto) auto}
.order-head{grid-template-columns:2fr 1fr 1fr}
.line{padding-top:16px;border-top:1px solid var(--line)}
.line.request{grid-template-columns:2fr 1fr 1fr;border:0}
.order-total{display:flex;justify-content:space-between;align-items:center;margin:0 0 20px;font-size:16px}
.el-input-number{width:100%}
@media(max-width:800px){.line,.line.request,.order-head{grid-template-columns:repeat(2,minmax(0,1fr));gap:0 12px}.el-form-item:first-child{grid-column:1/-1}}
</style>
