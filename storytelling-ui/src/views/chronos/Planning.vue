<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { can } from '@/utils/permission'
import { get, post, planningUrl, planUrl, type Page, type Detail, type Day, type Plan, type Position, type Origin, type Warehouse } from '@/api/chronos'
import { amounts, blankWeek, candidates, copyWeek, cost, inputProblem, sourceLabel } from './planning'
import WeekInputs from './WeekInputs.vue'
import DecisionReview from './DecisionReview.vue'

type Line = {
  product:Position; days:Day[]; choices:string; fee?:number; origin?:Origin; schedule?:Day[]
  error?:string; result?:Detail; selected?:string; reason?:string
}
type Batch = { runKey:string; name:string; products:number; createdAt:string }
const props=defineProps<{warehouses:Warehouse[]}>()
const emit=defineEmits<{plans:[]}>()
const router=useRouter()
const route=useRoute()
const initialTarget=Number(route.query.target)
const initialSource=props.warehouses.find(w=>w.id===Number(route.query.source))?.id
const targetId=ref(props.warehouses.find(w=>w.id===initialTarget&&w.id!==initialSource)?.id
  ??(initialSource?props.warehouses.find(w=>w.id!==initialSource)!.id:props.warehouses[1].id))
const sourceId=ref(initialSource??props.warehouses.find(w=>w.id!==targetId.value)!.id)
const source=computed(()=>props.warehouses.find(w=>w.id===sourceId.value))
const target=computed(()=>props.warehouses.find(w=>w.id===targetId.value))
const busy=ref(false)
const loading=ref(false)
const error=ref('')
const history=ref<Batch[]>([])
const selectedBatch=ref<string>()
const runKey=ref<string>(crypto.randomUUID())
const name=ref('七日门店补货')
const search=ref('')
const page=ref(1)
const catalogue=ref<Page<Position>>({records:[],total:0})
const lines=ref<Line[]>([])
const activeId=ref<number>()
const active=computed(()=>lines.value.find(l=>l.product.productId===activeId.value))
const review=ref<InstanceType<typeof DecisionReview>>()
const frozen=computed(()=>!!selectedBatch.value || lines.value.some(l=>l.result))
const adopting=computed(()=>lines.value.filter(l=>l.result&&!l.result.planId&&selected(l)?.result.quantity))
const selected=(l:Line)=>l.result?.baseline.branches.find(b=>b.id===l.selected)
const controls=computed(()=>can('erp:inventory:transfer'))
const procurement=computed(()=>can('erp:purchase:request')||can('erp:trade:edit'))
const chosen=(product:Position)=>lines.value.find(l=>l.product.productId===product.productId)
const warning=(l:Line)=>inputProblem(l.days,amounts(l.choices),l.fee)
const stresses=(l:Line,qty:number)=>l.result?.stress.map(c=>c.branches.find(b=>b.result.quantity===qty)!.result.shortage)??[]
const inventoryParams=()=>({sourceId:sourceId.value,targetId:targetId.value})
const initial=Number(route.query.product)
const empty=(product:Position):Line=>({product,days:blankWeek(),choices:''})
async function load(current=1,focus?:number){
  loading.value=true
  error.value=''
  try{
    catalogue.value=await get<Page<Position>>(`${planningUrl}/items`,{...inventoryParams(),current,size:6,keyword:search.value})
    page.value=current
    if(focus){
      const p=await lookup(focus)
      if(p)add(p)
      else error.value='商品已停用或不存在'
    }
  } catch{error.value='库存读取失败，请重新查询'}
  finally{loading.value=false}
}
async function lookup(productId:number){
  return (await get<Page<Position>>(`${planningUrl}/items`,{...inventoryParams(),productId})).records[0]
}
async function batches(){
  try{history.value=await get<Batch[]>(`${planningUrl}/batches`)}
  catch{error.value='历史批次暂不可用'}
}
function add(p:Position){
  if(!chosen(p)){
    if(frozen.value)return
    if(lines.value.length>=20)return ElMessage.warning('每批最多 20 种商品')
    lines.value.push(empty(p))
  }
  activeId.value=p.productId
}
function remove(p:Position){
  lines.value=lines.value.filter(l=>l.product.productId!==p.productId)
  if(activeId.value===p.productId)activeId.value=lines.value[0]?.product.productId
}
async function restore(key:string){
  busy.value=true
  try{
    const data=await get<Detail[]>(`${planningUrl}/batches/${key}`)
    const run=data[0]?.run
    if(!run)throw new Error('批次不存在')
    sourceId.value=run.input.assumptions.sourceId
    targetId.value=run.input.assumptions.targetId
    name.value=run.name
    selectedBatch.value=key
    runKey.value=key
    lines.value=data.map(result=>{
      const {input,origin,schedule,unitFee,amounts}=result.run!
      const product={productId:input.productId,productName:result.productName,productCode:result.productCode,
        sourceAvailable:result.sourceAvailable,available:result.targetAvailable,revision:input.revision} as Position
      return {product,days:copyWeek(input.assumptions.days),origin,schedule,fee:unitFee??undefined,choices:amounts.join(', '),
        result,selected:result.adoptedBranch??result.baseline.branches[0].id}
    })
    activeId.value=lines.value[0].product.productId
    await load()
  }catch{error.value='未能恢复已保存的批次'}
  finally{busy.value=false}
}
async function start(copy=false){
  if(!frozen.value&&lines.value.length&&!await ElMessageBox.confirm('移除尚未保存的商品与输入？','新建批次').catch(()=>false))return
  selectedBatch.value=undefined
  runKey.value=crypto.randomUUID()
  if(!copy){lines.value=[];activeId.value=undefined;name.value='七日门店补货';return}
  busy.value=true
  try{
    for(const l of lines.value){
      l.result=undefined;l.selected=undefined;l.reason=undefined
      await update(l)
    }
  }finally{busy.value=false}
}
async function update(l:Line){
  try{
    const product=await lookup(l.product.productId)
    if(!product)throw new Error('商品不可用')
    l.product=product
    l.error=''
  }catch{l.error='请检查商品与仓库是否启用'}
}
async function calculate(rows:Line[]){
  if(!name.value.trim())return ElMessage.warning('请填写批次名称')
  busy.value=true
  try{
    for(const l of rows){
      if(l.result)continue
      const p=l.product
      l.error=warning(l)
      if(l.error)continue
      const quantities=l.choices.trim()?amounts(l.choices):candidates(l.days,p.sourceAvailable,p.available)
      if(!l.days.some(d=>d.targetDemand||d.sourceDemand)&&!quantities.length){
        l.error='请先填写需求或调拨量'
        continue
      }
      try{
        l.result=await post<Detail>(`${planningUrl}/runs`,{
          runKey:runKey.value,name:name.value.trim(),mode:'BATCH',unitFee:l.fee,origin:l.origin,schedule:l.schedule,
          amounts:quantities,input:{productId:p.productId,revision:p.revision,
            assumptions:{...inventoryParams(),days:l.days}}
        })
        l.selected=l.result.adoptedBranch??l.result.baseline.branches[0].id
      }catch(e){l.error=(e as Error).message}
    }
    await batches()
  }finally{busy.value=false}
}
async function createDrafts(rows:Line[]){
  const answer=await ElMessageBox.prompt(`为 ${rows.length} 种商品分别建草稿，提交后需独立审批。`,'建立调拨草稿',{
    inputValue:rows[0]?.reason||name.value,inputValidator:v=>!!v?.trim()&&v.trim().length<=200||'请填写调拨原因（最多 200 字）'
  }).catch(()=>null)
  if(!answer)return
  busy.value=true
  try{
    for(const l of rows){
      const branch=selected(l)
      if(!l.result||!branch||l.result.planId)continue
      l.reason??=answer.value.trim()
      try{
        const plan=await post<Plan>(planUrl,{businessNo:`SIM-${branch.id}`,productId:l.product.productId,
          revision:l.product.revision,warehouseId:sourceId.value,targetWarehouseId:targetId.value,
          quantity:branch.result.quantity,branchId:branch.id,reason:l.reason})
        l.result.planId=plan.id
        l.error=''
      }catch(e){l.error=(e as Error).message}
    }
    const count=rows.filter(l=>l.result?.planId).length
    if(count)ElMessage.success(`已建立 ${count} 张草稿，请前往调拨申请提交`)
  }finally{busy.value=false}
}
function purchase(l:Line){
  const gap=selected(l)?.result.shortage||Math.max(1,l.product.minStock-l.product.available)
  router.push({path:'/trade/purchases',query:{productId:l.product.productId,warehouseId:targetId.value,quantity:gap}})
}
onMounted(()=>{load(1,initial);batches()})
</script>

<template>
  <section data-testid="planning">
    <div class="ch-heading">
      <div class="ch-action">
        <label>调出仓 <select class="ch-select" v-model="sourceId" :disabled="!!lines.length||busy||loading" @change="load()">
          <option v-for="w in warehouses" :key="w.id" :value="w.id">{{w.warehouseName}}</option>
        </select></label>
        <label>调入仓 <select class="ch-select" v-model="targetId" :disabled="!!lines.length||busy||loading" @change="load()">
          <option v-for="w in warehouses" :key="w.id" :value="w.id">{{w.warehouseName}}</option>
        </select></label>
      </div>
      <div class="ch-action">
        <select :value="selectedBatch||''" aria-label="历史批次" class="ch-select" :disabled="busy" @change="restore(($event.target as HTMLSelectElement).value)">
          <option value="" disabled>历史批次</option>
          <option v-for="b in history" :value="b.runKey" :key="b.runKey">{{b.name}} · {{b.products}} 种 · {{b.createdAt.slice(0,16).replace('T',' ')}}</option>
        </select>
        <el-button :disabled="busy" @click="start()">新建批次</el-button>
      </div>
    </div>
    <p class="ch-risk" v-if="error">{{error}}</p>
    <p class="ch-risk" v-if="sourceId===targetId">请选择不同的调出仓与调入仓。</p>
    <div class="workspace-split planning-split" v-else>
      <div>
        <template v-if="!frozen">
          <div class="ch-heading">
            <h3>可补货商品</h3>
            <el-input v-model="search" data-testid="planner-search" placeholder="搜索商品名称或编码" clearable style="width:min(260px,100%)"
              @keyup.enter="load()" @clear="load()"><template #append><el-button :loading="loading" @click="load()">查询</el-button></template></el-input>
          </div>
          <table class="ch-table list" v-loading="loading">
            <thead><tr><th>商品</th><th>调出可用</th><th>调入可用</th><th>下限</th><th></th></tr></thead>
            <tbody><tr v-for="p in catalogue.records" :key="p.productId" data-testid="planner-product" :class="{current:p.productId===activeId}">
              <td><b>{{p.productName}}</b><small>{{p.productCode}}</small></td>
              <td>{{p.sourceAvailable}}</td><td :class="{'ch-risk':p.level==='LOW'}">{{p.available}}<small v-if="p.missing">未建仓位</small></td>
              <td>{{p.minStock}}</td>
              <td><el-button link type="primary" :disabled="busy||loading" @click="add(p)">{{chosen(p)?'编辑':'加入'}}</el-button></td>
            </tr></tbody>
          </table>
          <el-empty v-if="!catalogue.total&&!loading" description="没有匹配的商品" :image-size="48"/>
          <el-pagination :current-page="page" :page-size="6" :total="catalogue.total" layout="total,prev,pager,next" :pager-count="5" hide-on-single-page @current-change="load($event)"/>
        </template>
        <div class="ch-heading batch-name">
          <h3>补货批次 · {{lines.length}} 种</h3>
          <input class="ch-select" aria-label="批次名称" v-model="name" maxlength="80" :disabled="busy||frozen"/>
        </div>
        <p v-if="!lines.length" class="ch-muted">从上方加入商品，逐行填写到货与需求。每批最多 20 种商品。</p>
        <template v-else>
          <table class="ch-table list">
            <thead><tr><th>商品</th><th>七天需求</th><th>调拨</th><th>缺货</th><th>状态</th></tr></thead>
            <tbody><tr v-for="l in lines" :key="l.product.productId" data-testid="planner-line"
              @click="activeId=l.product.productId" :class="{current:l.product.productId===activeId}">
              <td><button @click="activeId=l.product.productId">{{l.product.productName}}</button><small>{{l.product.productCode}} · V{{l.product.revision}}</small></td>
              <td>{{l.days.reduce((n,d)=>n+d.targetDemand,0)}}</td><td>{{selected(l)?.result.quantity??'—'}}</td><td>{{selected(l)?.result.shortage??'—'}}</td>
              <td><span class="status-chip" :class="{'ch-risk':l.error}">{{l.error?'待处理':l.result?.planId?'已建单':l.result?'已推演':'待推演'}}</span></td>
            </tr></tbody>
          </table>
          <div class="ch-action">
            <el-button v-if="can('erp:planning:run')&&!selectedBatch && lines.some(l=>!l.result)" type="primary" :loading="busy" @click="calculate(lines)">{{frozen?'重试未完成行':'批量推演'}}</el-button>
            <p class="ch-muted" v-if="!can('erp:planning:run')">只读查看库存、订单需求及收发计划。</p>
            <el-button v-if="controls&&adopting.length&&!selectedBatch" type="primary" :disabled="busy" @click="createDrafts(adopting)">建立 {{adopting.length}} 张草稿</el-button>
            <el-button v-if="frozen && can('erp:planning:run')" :disabled="busy" @click="start(true)">复制到最新库存</el-button>
            <el-button v-if="lines.some(l=>l.result?.planId)" :disabled="busy" @click="emit('plans')">查看调拨申请</el-button>
          </div>
          <p v-if="selectedBatch" class="ch-muted">正在查看已保存的批次。重新推演后才可创建新申请。</p>
        </template>
      </div>
      <aside class="planner-editor" v-if="active" :key="`product-${activeId}`">
        <div class="ch-heading">
          <div><h3>{{active.product.productName}}</h3><small>{{active.product.productCode}} · V{{active.product.revision}}</small></div>
          <el-button link v-if="!frozen" @click="remove(active.product)" :disabled="busy">移除</el-button>
        </div>
        <div class="ch-row"><span>{{source?.warehouseName}} 可用 <b>{{active.product.sourceAvailable}}</b></span><span>{{target?.warehouseName}} 可用 <b>{{active.product.available}}</b></span></div>
        <p v-if="active.error" role="alert" class="ch-risk">{{active.error}}</p>
        <template v-if="active.result">
          <h3>方案对比</h3>
          <p class="ch-muted">选择首日调拨量，比较七天缺货。延迟指到货晚两天，增长指需求增加 20%。</p>
          <table class="ch-table">
            <thead><tr><th>调拨</th><th>正常</th><th>延迟</th><th>增长</th><th>费用</th></tr></thead>
            <tbody><tr v-for="b in active.result.baseline.branches" :key="b.id" :class="{'ch-best':active.selected===b.id}">
              <td><label><input type="radio" v-model="active.selected" :value="b.id" :disabled="!!active.result.planId||busy||!!active.reason"/>{{b.result.quantity}}</label></td>
              <td v-for="(n,i) in stresses(active,b.result.quantity)" :key="i">{{n}}</td><td>{{cost(b.result.quantity,active.fee)}}</td>
            </tr></tbody>
          </table>
          <div class="ch-action">
            <el-button v-if="controls && !active.result.planId && !selectedBatch && selected(active)?.result.quantity" :disabled="busy" type="primary" @click="createDrafts([active])">{{active.error?'重试建单':'建草稿'}}</el-button>
            <el-button :disabled="!active.selected" @click="review?.open(active.result.baseline.id,active.selected!)">复盘</el-button>
            <el-button v-if="procurement&&selected(active)?.result.shortage" @click="purchase(active)">转采购需求</el-button>
          </div>
          <p class="ch-muted">{{sourceLabel(active.origin)}}{{active.schedule?' · 已合并采销剩余量':''}}</p>
          <details><summary>核对原始输入与修订</summary>
            <table class="ch-table"><thead><tr><th>日期</th><th>调出到货</th><th>调出需求</th><th>调入到货</th><th>调入需求</th></tr></thead>
            <tbody><tr v-for="(d,i) in active.days" :key="i"><th>D{{i+1}}</th><td>{{d.sourceIn}}</td><td>{{d.sourceDemand}}</td><td>{{d.targetIn}}</td><td>{{d.targetDemand}}</td></tr></tbody></table>
          </details>
        </template>
        <template v-else-if="source&&target">
          <WeekInputs :product="active.product" :source="source" :target="target" :days="active.days" :historical="false"
            v-model:origin="active.origin" v-model:schedule="active.schedule" :disabled="busy"/>
          <label>候选调拨量<input class="ch-select" v-model="active.choices" :disabled="busy" placeholder="留空按缺口估算，或输入 20,30,40"/></label>
          <label>单位调拨费（元）<el-input-number v-model="active.fee" :disabled="busy" :controls="false" :min="0" :precision="2" placeholder="选填"/></label>
          <div class="ch-action">
            <el-button v-if="active.error" type="primary" :disabled="busy" @click="update(active)">更新本行库存</el-button>
            <el-button v-if="procurement&&active.product.available<=active.product.minStock" :disabled="busy" @click="purchase(active)">转采购需求</el-button>
          </div>
        </template>
      </aside>
      <aside v-else class="planner-editor">
        <h3>七日需求与到货</h3>
        <p class="ch-muted">加入商品后，可读取实付件数、导入文件或手填，再选择是否合并已审批的收发计划。</p>
        <div class="ch-row"><span>{{source?.warehouseName}}</span><span>调出仓</span></div>
        <div class="ch-row"><span>{{target?.warehouseName}}</span><span>调入仓</span></div>
      </aside>
    </div>
    <DecisionReview ref="review"/>
  </section>
</template>
<style scoped>
.planning-split { grid-template-columns:minmax(0,1fr) minmax(355px,36%) }
.planner-editor { border-left:1px solid var(--line); padding-left:24px; overflow-wrap:anywhere }
.planner-editor>label { display:block; margin:12px 0 }
.planner-editor p { margin:10px 0 16px }
.ch-action label select { width:104px;margin-left:5px }
.batch-name { margin:26px 0 12px }
.ch-table.list { table-layout:fixed }
.list th:first-child,.list td:first-child { width:36%;text-align:left;padding-left:10px;overflow-wrap:anywhere }
.list button { color:var(--brand);text-align:left;font:inherit;font-weight:600;background:none;border:0;padding:0;cursor:pointer }
.list small { display:block; font-size:12px; line-height:1.4 }
.list .current { background:var(--tint); box-shadow:inset 3px 0 var(--brand) }
.list tr[data-testid=planner-line] { cursor:pointer }
summary { color:var(--brand);cursor:pointer;margin:10px 0 }
@media(max-width:1090px) {
  .planning-split{ grid-template-columns:1fr }
  .planner-editor{ border:0;padding:20px 0;border-top:1px solid var(--line) }
}
@media(max-width:580px) {
  .ch-action label select { width:78px }
  .list td,.list th { padding:8px 2px;overflow-wrap:anywhere }
  .list .status-chip { font-size:12px }
}
</style>
