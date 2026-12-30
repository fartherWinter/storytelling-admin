<script setup lang="ts">
import { ref, computed, onActivated, onBeforeUnmount, shallowRef } from 'vue'
import { useRoute } from 'vue-router'
import { can } from '@/utils/permission'
import { getStockProducts } from '@/api/erp'
import { type Leg, type Plan, type Product, type Warehouse, get, stockActions } from '@/api/chronos'
import { frameAt } from '../chronos/timeline'
import type { Timeline } from '../chronos/timeline.worker'
import Simulation from '../chronos/Simulation.vue'
import PlanList from '../chronos/PlanList.vue'
import StockChart from '../chronos/StockChart.vue'
import '../chronos/workspace.css'

const route = useRoute()
const tab = ref('history')
const tabs = computed(()=>[
  ['history','库存回放'], ['simulate','平行推演'],
  ...(can('erp:inventory:transfer') ? [['plans','调拨申请']] : [])
])
const product = ref<number>()
const products = ref<Product[]>([])
const selected = computed(()=>products.value.find(p=>p.productId===product.value))
const warehouses = ref<Warehouse[]>([])
const totals = ref<{totalQuantity:number; totalValue:number; warningCount:number; productCount:number}>()
const legs = shallowRef<Leg[]>([])
const timeline = shallowRef<Timeline>()
const cursor = ref(0)
const active = computed(()=>timeline.value && frameAt(timeline.value,legs.value,cursor.value))
const latest = computed(()=>legs.value.at(-1)?.revision ?? 0)
const chart = computed(()=>{
  const {stride,points} = timeline.value!
  const index = Math.ceil(cursor.value/stride)
  const samples:{revision:number;balances:Record<number,number>}[] = [...points]
  if (samples[index].revision!==cursor.value) samples.splice(index,0,active.value!)
  return { index, axis:samples.map(p=>`V${p.revision}`), lines:warehouses.value.map(w=>({
    name:w.warehouseName,data:samples.map(p=>p.balances[w.id]||0)
  })) }
})
const retry = ref<Plan>()
const busy = ref(false)
const error = ref('')
const worker = new Worker(new URL('../chronos/timeline.worker.ts', import.meta.url),{type:'module'})
worker.onmessage = ({data}:MessageEvent<Timeline>)=>{
  timeline.value = data
  cursor.value = latest.value
  busy.value = false
}
worker.onerror = ()=>{ busy.value=false; error.value='时间轴处理失败，请刷新页面' }
onBeforeUnmount(()=>worker.terminate())
async function search(keyword = '') {
  const records:Product[] = (await getStockProducts({productCode:keyword})).data.records
  if (selected.value && !records.some(p=>p.productId===product.value)) records.push(selected.value)
  products.value = records
}
async function load() {
  busy.value = true
  error.value = ''
  timeline.value = undefined
  legs.value = []
  try {
    totals.value = await get('/erp/inventory/statistics')
    if (!product.value) { busy.value=false; return }
    legs.value = await get<Leg[]>('/erp/inventory/timeline',{productId:product.value})
    const packed = new Float64Array(legs.value.length*3)
    legs.value.forEach((leg,i)=>{
      packed[i*3] = leg.revision
      packed[i*3+1] = leg.warehouseId
      packed[i*3+2] = leg.after
    })
    worker.postMessage(packed,[packed.buffer])
  } catch { busy.value=false; error.value='无法加载库存，请稍后刷新' }
}
async function restart(plan:Plan) {
  retry.value = plan
  product.value = plan.request.productId
  tab.value = 'simulate'
  await load()
}
onActivated(async()=>{
  tab.value = route.query.tab==='plans' && can('erp:inventory:transfer')?'plans':'history'
  busy.value = true
  try {
    warehouses.value = await get('/erp/inventory/warehouses')
    await search()
    product.value = Number(route.query.product)||product.value||products.value.find(p=>p.productCode==='CHRONOS-01')?.productId||products.value[0]?.productId
    await load()
  } catch { busy.value=false; error.value='商品或仓库暂时不可用' }
})
</script>
<template>
  <section class="chronos" data-testid="chronos">
    <header class="ch-heading">
      <div><small>CHRONOS &nbsp; / &nbsp; 库存与决策</small><h2>经营时间机</h2></div>
      <div class="ch-action">
        <el-button @click="load" :loading="busy">刷新数据</el-button>
        <el-button type="primary" @click="$router.push('/erp/inventory')">库存管理 <el-icon><Right /></el-icon></el-button>
      </div>
    </header>
    <div class="ch-stats">
      <div><span>全仓现存量</span><strong>{{ totals?.totalQuantity?.toLocaleString() ?? '—' }}</strong></div>
      <div><span>库存金额 · 元</span><strong>{{ totals?.totalValue?.toLocaleString('zh-CN',{minimumFractionDigits:2}) ?? '—' }}</strong></div>
      <div><span>在库商品</span><strong>{{ totals?.productCount ?? '—' }}</strong></div>
      <div><span>预警仓位</span><strong class="ch-risk">{{ totals?.warningCount ?? '—' }}</strong></div>
    </div>
    <nav class="ch-tabs" aria-label="工作模式">
      <button v-for="[key,name] in tabs" :key="key" :aria-pressed="tab===key" @click="tab=key">{{ name }}</button>
    </nav>
    <PlanList v-if="tab==='plans'" @refresh="load" @retry="restart"/>
    <template v-else>
      <div class="ch-heading">
        <el-select v-model="product" data-testid="chronos-product" placeholder="选择商品或输入商品编码" filterable remote :remote-method="search"
          :disabled="busy" @change="retry=undefined; load()" @focus="search()" style="width: min(100%,360px)" aria-label="商品">
          <el-option v-for="p in products" :key="p.productId" :value="p.productId" :label="`${p.productCode}  ·  ${p.productName}`"/>
        </el-select>
        <div v-if="active" class="ch-badge" :class="{'ch-historical':cursor!==latest}">
          {{ cursor===latest?'当前库存':'历史快照' }} · V{{ active.revision }}
        </div>
      </div>
      <p v-if="error" class="ch-risk">{{ error }}</p>
      <el-empty v-else-if="!product && !busy" description="还没有库存商品，请先创建商品并入库" />
      <el-skeleton v-else-if="busy" :rows="6" animated/>
      <template v-else-if="active">
        <div v-if="tab==='history'" class="ch-split ch-history">
          <article class="ch-panel">
            <header class="ch-heading">
              <h3>仓库余额变化</h3>
              <small>共 {{ latest }} 笔单据<template v-if="timeline && timeline.stride>1"> · 每 {{ timeline.stride }} 笔采样，滑块可逐笔查看</template></small>
            </header>
            <StockChart label="各仓库按单据版本的结余变化" :axis="chart.axis" :lines="chart.lines" :cursor="chart.index"/>
            <div class="ch-slider">
              <button :disabled="!cursor" @click="cursor--" aria-label="上一笔">‹</button>
              <input type="range" min="0" :max="latest" v-model.number="cursor" aria-label="库存版本"/>
              <button :disabled="cursor===latest" @click="cursor++" aria-label="下一笔">›</button>
            </div>
            <div class="ch-heading">
              <small>{{ cursor===0?'初始库存':active.legs[0].at.replace('T',' ') }}</small>
              <el-button type="primary" @click="tab='simulate'">从此处推演</el-button>
            </div>
          </article>
          <article class="ch-panel">
            <h3>版本 V{{ cursor }} · 仓库结余</h3>
            <div class="ch-row" v-for="w in warehouses" :key="w.id">
              <span>{{ w.warehouseName }}</span><b>{{ active.balances[w.id] || 0 }} 件</b>
            </div>
            <h3 class="ch-subhead">{{ cursor ? stockActions[active.legs[0].action] : '期初' }}</h3>
            <div v-if="cursor">
              <p v-for="leg in active.legs" :key="leg.warehouseId">{{ leg.warehouseName }} · {{ leg.before }} → {{ leg.after }}
                <b :class="leg.delta<0?'ch-risk':'ch-green'">{{ leg.delta>0?'+':'' }}{{ leg.delta }}</b></p>
              <p>{{ active.legs[0].reason }}</p>
              <small>{{ active.legs[0].operator }} · {{ active.legs[0].businessNo }}</small>
            </div>
          </article>
        </div>
        <Simulation v-else-if="warehouses.length>=2" :product-id="product!" :product="selected" :latest="latest" :warehouses="warehouses" :frame="active"
          :retry="retry" @latest="cursor=latest" @seek="cursor=$event" @plans="tab='plans'"/>
        <el-empty v-else description="需要两个启用的仓库才能模拟调拨"/>
      </template>
    </template>
  </section>
</template>
