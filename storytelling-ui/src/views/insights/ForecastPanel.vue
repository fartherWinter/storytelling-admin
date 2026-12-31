<script setup lang="ts">
import { computed, ref } from 'vue'
import StockChart from '../chronos/StockChart.vue'
import RiskOrders from './RiskOrders.vue'
import ExecutionReview from './ExecutionReview.vue'
import { cashDifference, forecast, forecastCsv, type Result, type Review, type ScenarioName } from './projection'

const props = defineProps<{ base:Result; stress?:Result; review?:Review; id?:string }>()
const metrics = [
  {key:'minimum',name:'最低现金余额'}, {key:'gap',name:'资金缺口'}, {key:'shortage',name:'累计缺料量'},
  {key:'delayed',name:'延期单数'}, {key:'margin',name:'预计毛利'}
] as const
const columns = [
  {key:'net',name:'当日净收支'}, {key:'cash',name:'日末现金余额'},
  {key:'added',name:'新增缺料'}, {key:'shortage',name:'累计缺料量'}, {key:'margin',name:'累计毛利'}
] as const
const series = computed(() => {
  const rows = [forecast(props.base,'基线')]
  if (props.stress) rows.push(forecast(props.stress,'压力情景'))
  return rows
})
const chart = ref<'net'|'added'|'margin'>('net')
const lines = computed(() => series.value.map(s => ({name:s.label, data:s.days.map(d => d[chart.value])})))
const onlyRisk = ref(false)
const tab=ref('days'),selection=ref<{scenario:ScenarioName;day:number}>()
const filter=ref<{document:string}>()
function reviewOrder(document:string){
  filter.value={document}
  tab.value='review'
}
function inspect(day:number,index:number){
  selection.value={scenario:index?'stress':'baseline',day}
  tab.value='risks'
}
const days = computed(() => series.value[0].days.filter((day,i) =>
  !onlyRisk.value || series.value.some(s => s.days[i].negative || s.days[i].added > 0)))
const variance = computed(() => props.review && cashDifference(props.review.cash, props.review.expected.cash))
function fmt(n:number|null|undefined,key='cash') {
  const digits=['delayed','shortage','added'].includes(key)?0:2
  return n == null ? '未开账' : Number(n).toLocaleString('zh-CN',{minimumFractionDigits:digits,maximumFractionDigits:digits})
}
function when(day?:number|null) {
  if (day === null) return '未开账'
  if (day === undefined) return '无'
  return day === 0 ? '期初' : `第 ${day} 天`
}
function download() {
  const link = document.createElement('a')
  link.href = URL.createObjectURL(new Blob([forecastCsv(series.value,props.id)], {type:'text/csv;charset=utf-8'}))
  link.download = `经营推演-${props.base.days.length}天-${props.id ?? '当前基线'}.csv`
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href),1000)
}
</script>

<template>
  <section class="metrics">
    <div v-for="m in metrics" :key="m.key">
      {{ m.name }}<strong>{{ fmt(base[m.key],m.key) }}</strong>
      <span v-if="stress" class="contrast">压力 {{ fmt(stress[m.key],m.key) }}</span>
    </div>
  </section>
  <section class="outlook">
    <div>
      <div class="switch">
        <h3>逐日走势 · {{ chart==='added' ? '件' : '元' }}</h3>
        <el-radio-group v-model="chart" size="small" aria-label="走势指标">
          <el-radio-button value="net">净收支</el-radio-button>
          <el-radio-button value="added">新增缺料</el-radio-button>
          <el-radio-button value="margin">累计毛利</el-radio-button>
        </el-radio-group>
      </div>
      <StockChart class="trend" :label="`${columns.find(c=>c.key===chart)?.name}走势，数值见逐日预测`"
        :axis="base.days.map(d=>'D'+d.day)" :lines="lines"/>
    </div>
    <aside>
      <h3>风险日</h3>
      <div v-for="(s,index) in series" :key="s.label" class="signals">
        <b>{{ s.label }}</b>
        <span>现金首次为负 <strong :class="{warn:s.firstNegative!=null}">{{ when(s.firstNegative) }}</strong></span>
        <span>首次缺料 <el-button v-if="s.firstShortage" type="primary" link @click="inspect(s.firstShortage,index)">{{ when(s.firstShortage) }} · 明细</el-button><strong v-else>无</strong></span>
      </div>
      <p class="muted">最低现金含期初。按仓计算缺料，到期日记一次，后续到货不冲减。</p>
    </aside>
  </section>
  <section v-if="review" class="review">
    <b>第 {{ review.day }} 天复盘{{ review.partial ? '（当日未结束，进行中）' : '（周期已结束）' }}</b>
    <span>实际净发货额 {{ fmt(review.revenue) }}</span>
    <span>实际现金 {{ fmt(review.cash) }}</span>
    <span>同期基线 {{ fmt(review.expected.cash) }}</span>
    <span v-if="variance!=null" :class="{warn:variance<0}">现金偏差 {{ variance>0?'+':'' }}{{ fmt(variance) }} 元</span>
  </section>
  <el-tabs v-model="tab">
    <el-tab-pane label="逐日预测" name="days">
      <div class="switch">
        <el-checkbox v-model="onlyRisk">仅看日末现金为负或新增缺料的日期</el-checkbox>
        <el-button @click="download">导出全部逐日明细</el-button>
      </div>
      <p v-if="stress" class="muted">上行是基线，下行蓝字为压力情景。任一情景出现风险即显示该日。</p>
      <el-table :data="days" max-height="460" empty-text="没有符合条件的日期">
        <el-table-column label="天数" prop="day" width="68" fixed/>
        <el-table-column v-for="m in columns" :key="m.key" :label="m.name" min-width="128" align="right">
          <template #default="{row}">
            <template v-for="(s,index) in series" :key="s.label">
              <span :class="{contrast:index}">
                <el-button v-if="m.key==='added'&&s.days[row.day-1].added" link type="primary" :aria-label="`${s.label}第${row.day}天缺料明细`" @click="inspect(row.day,index)">{{s.days[row.day-1].added}} · 查看</el-button>
                <template v-else>{{fmt(s.days[row.day-1][m.key],m.key)}}</template>
              </span>
            </template>
          </template>
        </el-table-column>
      </el-table>
    </el-tab-pane>
    <el-tab-pane label="缺料与延期" name="risks"><RiskOrders :id="id" :base="base" :stress="stress" :selection="selection" @review="reviewOrder"/></el-tab-pane>
    <el-tab-pane v-if="review&&id" label="履约复盘" name="review">
      <ExecutionReview :id="id" :review="review" :filter="filter" :active="tab==='review'"/>
    </el-tab-pane>
  </el-tabs>
  <p class="muted">金额单位为元。按到期日收付，未履约销售按可交付量预计；毛利按结存均价或商品采购价估算。未开账时只预测净收支。</p>
</template>

<style scoped>
.metrics,.switch,.review{display:flex;flex-wrap:wrap;align-items:center;gap:10px 24px}
.metrics>div,.outlook>div{min-width:0;overflow-wrap:anywhere}.contrast{display:block;color:var(--brand);font-size:13px;margin-top:4px}
.outlook{display:grid;grid-template-columns:minmax(0,1fr) minmax(245px,28%);gap:28px;margin:22px 0 16px}
.switch{justify-content:space-between;margin-bottom:8px}.trend{height:220px}
aside{border-left:1px solid var(--line);padding-left:24px}.signals{display:grid;gap:7px;margin-top:14px}
.signals span{display:flex;justify-content:space-between;color:var(--slate)}.signals strong{color:var(--ink)}.warn,.signals .warn{color:var(--el-color-warning)}
.review{background:var(--tint);border-radius:8px;padding:12px 16px;margin-bottom:12px;line-height:1.6}
.muted{line-height:1.7}.switch :deep(.el-checkbox__label){white-space:normal}
@media(max-width:980px){.outlook{grid-template-columns:minmax(0,1fr);gap:12px}aside{padding:0;border:0}.trend{height:180px}}
</style>
