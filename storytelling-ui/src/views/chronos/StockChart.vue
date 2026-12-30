<template>
  <div ref="container" class="stock-chart" role="img" :aria-label="label"></div>
</template>

<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import { init, type ECharts } from 'echarts'
const props = defineProps<{ label:string; axis:string[]; lines:{ name:string; data:number[] }[]; cursor?:number }>()
const container = ref<HTMLDivElement>()
let chart:ECharts
const resize = new ResizeObserver(() => chart?.resize())
function draw() {
  chart.setOption({
    animation:false,
    color:['#097e76','#4871ce','#db8128','#965da8','#266687'],
    grid:{ left:12, right:20, top:46, bottom:6, containLabel:true },
    tooltip:{ trigger:'axis', renderMode:'richText' },
    legend:{ left:4, top:4, itemWidth:14, itemHeight:8, textStyle:{ color:'#52667c' } },
    xAxis:{ type:'category', boundaryGap:false, data:props.axis, axisLine:{ show:false }, axisTick:{ show:false } },
    yAxis:{ type:'value', minInterval:1, splitLine:{ lineStyle:{ color:'#eaf0f5', type:'dashed' } } },
    series:props.lines.map((line,i) => ({
      ...line, type:'line', symbol:'circle', symbolSize:7, lineStyle:{ width:2.5 },
      markLine: i === 0 && props.cursor !== undefined ? {
        silent:true, symbol:'none', label:{show:false}, lineStyle:{color:'#c17126'}, data:[{xAxis:props.cursor}]
      }:undefined,
      areaStyle:{ opacity:.045 }
    }))
  }, true)
}
onMounted(() => {
  chart = init(container.value!)
  resize.observe(container.value!)
  draw()
})
watch(props, draw)
onBeforeUnmount(() => { resize.disconnect(); chart.dispose() })
</script>

<style scoped>.stock-chart { height:246px; min-width:0; width:100%; }</style>
