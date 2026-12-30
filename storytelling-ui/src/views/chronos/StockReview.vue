<script setup lang="ts">
import { stockActions } from '@/api/chronos'
import type { reconcile } from './reconcile'

defineProps<{revision:number; quantity:number; days:ReturnType<typeof reconcile>}>()
const signed = (n:number) => n > 0 ? `+${n}` : String(n)
</script>

<template>
  <div class="review">
    <h3>V{{ revision }} · {{ quantity ? `调拨 ${quantity} 件` : '不调拨' }}</h3>
    <p class="ch-muted">差额 = 实际结余 − 预测结余。当天统计到当前时刻，未来日期暂无实绩。</p>
    <article v-for="(day,i) in days" :key="day.date" data-testid="actual-day">
      <header>
        <h3>D{{ i+1 }} · {{ day.date }}</h3>
        <span v-if="day.partial" class="ch-badge">进行中</span>
      </header>
      <section v-for="row in day.rows" :key="row.id" :aria-label="row.name">
        <header>
          <h4>{{ row.name }}</h4>
          <span>预测 {{ row.forecast }} · 实际 {{ row.actual }}</span>
          <strong :class="row.gap ? 'ch-risk' : 'ch-green'">{{ row.gap ? `比预测${row.gap > 0 ? '多' : '少'} ${Math.abs(row.gap)} 件` : '持平' }}</strong>
        </header>
        <dl>
          <div><dt>昨日差额</dt><dd>{{ signed(row.previousGap) }}</dd></div>
          <div><dt>实际净变动</dt><dd>{{ signed(row.actualChange) }}</dd></div>
          <div><dt>预计净变动</dt><dd>{{ signed(row.expectedChange) }}</dd></div>
          <div><dt>今日差额</dt><dd>{{ signed(row.gap) }}</dd></div>
        </dl>
        <details v-if="row.movements.length">
          <summary>
            <b>{{ row.movements.length }} 笔单据</b>
            <span v-for="[action,total] in row.totals" :key="action">{{ stockActions[action] }} {{ signed(total) }}</span>
          </summary>
          <ol>
            <li v-for="leg in row.movements" :key="leg.revision">
              <b>V{{ leg.revision }} · {{ stockActions[leg.action] }}</b>
              <span>{{ leg.before }} → {{ leg.after }}（{{ signed(leg.delta) }}）</span>
              <small>{{ leg.businessNo }}</small>
            </li>
          </ol>
        </details>
        <p v-else class="ch-muted">当日无新增单据</p>
      </section>
    </article>
  </div>
</template>

<style scoped>
.review { overflow-wrap:anywhere; color:#152d45; font-size:14px; font-variant-numeric:tabular-nums }
article { margin-top:22px }
header { display:flex; align-items:center; flex-wrap:wrap; gap:6px 14px }
article > header { justify-content:space-between }
.ch-badge { font-size:12px }
section { margin-top:12px; padding:14px 16px 0; border:1px solid #dce6ed; border-radius:12px }
h4 { margin:0; font-size:16px }
header span, dt, small { color:#52677a; font-size:13px }
strong { margin-left:auto }
dl { display:grid; grid-template-columns:repeat(4,minmax(0,1fr)); margin:12px 0 0; padding:10px 0; border-radius:8px; text-align:center; background:#f4f8fa }
dl div { position:relative }
dl div + div::before { position:absolute; left:-5px; top:50%; transform:translateY(-50%); color:#53677b; content:'+' }
dl div:nth-child(3)::before { content:'−' }
dl div:last-child::before { content:'=' }
dd { margin:0; font-size:17px; font-weight:600 }
summary, section p { padding:12px 0; line-height:22px; font-size:13px }
summary { cursor:pointer; color:var(--brand) }
summary:focus-visible { outline:2px solid var(--brand); outline-offset:2px }
summary span { display:inline-block; margin-left:14px; color:#344f66 }
ol { list-style:none; padding:0; margin:0 }
li { display:flex; align-items:baseline; gap:2px 8px; flex-wrap:wrap; padding:9px 0; border-top:1px solid #e6edf3 }
li span { margin-left:auto }
li small { width:100%; user-select:text }
@media(max-width:500px) {
  section { padding:12px 10px 0 }
  header { column-gap:8px }
  dt { font-size:12px }
  summary span { margin-left:8px }
}
</style>
