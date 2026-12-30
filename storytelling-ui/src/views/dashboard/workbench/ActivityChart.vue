<script setup lang="ts">
import { computed } from 'vue'
import type { Daily } from './queues'
import {money} from '@/api/trade'
const props=defineProps<{rows:Daily[];day:string}>()
const ordered=computed(()=>[...props.rows].reverse())
const values=computed(()=>props.rows.flatMap(d=>[d.sales,d.purchases]))
const scale=computed(()=>{
  const high=Math.max(0,...values.value),low=Math.min(0,...values.value)
  return (value:number)=>10+(high-value)/(high-low||1)*98
})
const series=[{key:'sales',name:'净销售',color:'#3050cf'},{key:'purchases',name:'净采购',color:'#1a9079'}] as const
</script>
<template>
  <figure>
    <figcaption>近七日 · 元 <span v-for="s in series" :key="s.key" :style="{color:s.color}">● {{s.name}}</span></figcaption>
    <p v-if="values.every(v=>Number(v)===0)" class="muted">近七日净销售和净采购均为零</p>
    <svg v-else viewBox="0 0 322 136" role="img" aria-label="近七日净销售和净采购金额，按天分组">
      <path :d="`M0 ${scale(0)} H322`" stroke="#cbd4e5"/>
      <g v-for="(d,i) in ordered" :key="d.dayLabel" :transform="`translate(${i*46},0)`">
        <title>{{d.dayLabel}} 销售 {{money(d.sales)}} 采购 {{money(d.purchases)}}</title>
        <rect v-for="(s,j) in series" :key="s.key" :x="11+j*13" :y="scale(Math.max(0,d[s.key]))"
          width="11" :height="Math.abs(scale(d[s.key])-scale(0))" :fill="s.color" :opacity="d.dayLabel===day?1:.6" rx="2"/>
        <text x="23" y="129" font-size="11" text-anchor="middle" :fill="d.dayLabel===day?'#3050cf':'#657184'">{{d.dayLabel.slice(5)}}</text>
      </g>
    </svg>
  </figure>
</template>
<style scoped>
figure{margin:0 0 25px}figcaption{font-size:13px;color:var(--slate);display:flex;gap:18px;flex-wrap:wrap;margin:6px 0 16px}
svg{width:100%;display:block}p{background:var(--soft);border-radius:8px;padding:24px 12px;text-align:center}
</style>
