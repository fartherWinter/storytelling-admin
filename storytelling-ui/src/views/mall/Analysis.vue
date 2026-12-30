<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { init, type ECharts } from 'echarts'
import { read, yuan, type Analysis } from '@/api/mall'

const days = ref(30)
const data = ref<Analysis>()
const target = ref<HTMLDivElement>()
const busy = ref(false)
const error = ref(false)
const percent = (part:number, total:number) => total ? `${(part/total*100).toFixed(1)}%` : '—'
const series = computed(() => {
  if (!data.value) return []
  const points = new Map(data.value.daily.map(d => [d.day.slice(0,10),d]))
  const start = new Date(data.value.start.slice(0,10) + 'T00:00:00Z')
  return Array.from({length:days.value}, (_,i) => {
    const day = new Date(start.getTime()+i*86400000).toISOString().slice(0,10)
    return points.get(day) ?? {day,orders:0,revenue:0}
  })
})
let chart:ECharts|undefined
const resize = new ResizeObserver(() => chart?.resize())
watch(target, node => {
  chart?.dispose()
  resize.disconnect()
  if (!node) return
  chart = init(node)
  resize.observe(node)
  chart.setOption({
    animation:false, color:['#2f50cf','#148668'], grid:{top:48,left:8,right:12,bottom:8,containLabel:true},
    tooltip:{trigger:'axis',renderMode:'richText'},legend:{left:0,top:4,itemWidth:14,itemHeight:8},
    xAxis:{type:'category', data:series.value.map(d=>d.day.slice(5,10)),axisTick:{show:false}},
    yAxis:[{type:'value',splitLine:{lineStyle:{color:'#e8ecf4'}}},{type:'value',minInterval:1,splitLine:{show:false}}],
    series:[{type:'bar',name:'实付金额（元）',barMaxWidth:34,data:series.value.map(d=>d.revenue)},
      {type:'line',name:'实付订单',yAxisIndex:1,data:series.value.map(d=>d.orders)}]
  })
},{flush:'post'})
onBeforeUnmount(() => {chart?.dispose();resize.disconnect()})
async function load() {
  data.value = undefined
  busy.value = true
  error.value = false
  try { data.value = await read('analytics',{days:days.value}) }
  catch { error.value = true }
  finally {busy.value = false}
}
watch(days,load,{immediate:true})
defineExpose({load})
</script>
<template>
  <section class="analysis" data-testid="mall-analytics">
    <div class="toolbar">
      <el-radio-group v-model="days" :disabled="busy" aria-label="统计周期">
        <el-radio-button v-for="n in [7,30,90]" :key="n" :value="n">近 {{ n }} 天</el-radio-button>
      </el-radio-group>
      <span v-if="data" class="muted">{{ data.start }} 至 {{ data.end }} · 按支付日期统计，含今天</span>
    </div>
    <el-skeleton v-if="busy" :rows="6" animated/>
    <el-result v-else-if="error" title="经营数据加载失败"><template #extra><el-button @click="load">重试</el-button></template></el-result>
    <template v-else-if="data">
      <div class="measures numeric">
        <div>实付金额<strong>{{ yuan(data.sales.revenue) }}</strong></div>
        <div>实付订单<strong>{{ data.sales.orders }} 单</strong></div>
        <div>客单价<strong>{{ yuan(data.sales.average) }}</strong></div>
        <div>退款订单占比<strong>{{ percent(data.sales.refundOrders,data.sales.orders) }}</strong></div>
      </div>
      <div class="pair">
        <article><h3>成交趋势</h3>
          <div v-if="data.sales.orders" ref="target" class="plot" role="img" aria-label="每日实付金额与订单数"></div>
          <el-empty v-else description="所选期间没有实付订单" :image-size="70" />
        </article>
        <article>
          <h3>履约与口碑</h3>
          <dl class="numeric">
            <dt>已发货</dt><dd>{{ data.sales.shipped }} 单</dd>
            <dt>平均发货耗时</dt><dd>{{ data.sales.minutes == null ? '—' : `${(data.sales.minutes/60).toFixed(1)} 小时` }}</dd>
            <dt>发货中 24 小时内占比</dt><dd>{{ percent(data.sales.shippedWithinDay,data.sales.shipped) }}</dd>
            <dt>已登记退款</dt><dd>{{ yuan(data.sales.refunds) }}</dd>
            <dt>平均评分</dt><dd>{{ data.reviews.rating ?? '—' }} / 5</dd>
            <dt>差评（≤ 2 分）</dt><dd>{{ data.reviews.negative }} / {{ data.reviews.total }}</dd>
          </dl>
          <small class="muted">退款按本期实付订单的已退款状态统计。评分按本期提交的所有评价统计。</small>
        </article>
      </div>
      <article>
        <h3>商品实付排名 · 前 10 名</h3>
        <ol v-if="data.ranking.length" class="numeric">
          <li v-for="(item,i) in data.ranking" :key="item.id">
            <span>{{ String(i+1).padStart(2,'0') }}</span><b>{{ item.name }}</b><span>{{ item.quantity }} 件</span><strong>{{ yuan(item.amount) }}</strong>
          </li>
        </ol>
        <el-empty v-else description="暂无排名" :image-size="60" />
      </article>
    </template>
  </section>
</template>
<style scoped>
.analysis { display:grid;gap:18px;min-width:0;grid-template-columns:minmax(0,1fr) }
.measures,.pair { display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:18px }
.measures { border-block:1px solid #e5eaf1;padding:18px 0;color:#59677e }
.measures strong { display:block;font-size:clamp(17px,1.7vw,26px);color:#152238;overflow-wrap:anywhere;margin-top:8px }
.pair { grid-template-columns:minmax(0,2fr) minmax(285px,1fr) }
.plot { height:275px }
h3 { font-size:16px;margin:0 0 14px }
dl { display:grid;grid-template-columns:auto auto;gap:14px }
dt,li span { color:#63718a }
dd { margin:0;text-align:right;font-weight:600 }
ol { margin:0;padding:0 }
li { display:grid;grid-template-columns:24px 1fr auto minmax(90px,15%);gap:12px;padding:12px 0;border-top:1px solid #e5eaf1;overflow-wrap:anywhere }
li strong { text-align:right }
@media (max-width:930px) { .pair { grid-template-columns:minmax(0,1fr) }.measures { grid-template-columns:1fr 1fr } }
@media (max-width:550px) { li { font-size:13px;gap:6px } }
</style>
