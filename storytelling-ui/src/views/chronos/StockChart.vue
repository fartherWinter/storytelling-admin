<template>
  <div ref="container" class="stock-chart" role="img" :aria-label="label"></div>
</template>

<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import { init, type ECharts } from 'echarts'
const props = defineProps<{ label:string; axis:string[]; lines:{ name:string; data:number[] }[]; cursor?:number }>()
const container = ref<HTMLDivElement>()
let chart:ECharts | undefined
const resize = new ResizeObserver(() => {
  const node = container.value
  if (!node?.clientWidth || !node.clientHeight) return
  if (chart) chart.resize()
  else {
    chart = init(node)
    draw()
  }
})
function draw() {
  chart?.setOption({
    animation:false,
    color:['#2f50cf','#28a28d','#ce712a','#9359c6','#2992d8'],
    grid:{ left:12, right:20, top:46, bottom:6, containLabel:true },
    tooltip:{ trigger:'axis', renderMode:'richText' },
    legend:{ type:'scroll',left:4, top:4, itemWidth:14, itemHeight:8, textStyle:{ color:'#52667c' } },
    xAxis:{ type:'category', boundaryGap:false, data:props.axis, axisLine:{ show:false }, axisTick:{ show:false } },
    yAxis:{ type:'value', minInterval:1, splitLine:{ lineStyle:{ color:'#eaf0f5', type:'dashed' } } },
    series:props.lines.map((line,i) => ({
      ...line, type:'line', symbol:'circle', symbolSize:7, lineStyle:{ width:2.5 },
      markLine: i === 0 && props.cursor !== undefined ? {
        silent:true, symbol:'none', label:{show:false}, lineStyle:{color:'#8f9fda'}, data:[{xAxis:props.cursor}]
      }:undefined,
      areaStyle:{ opacity:.045 }
    }))
  }, true)
}
onMounted(() => {
  resize.observe(container.value!)
})
watch(props, draw)
onBeforeUnmount(() => { resize.disconnect(); chart?.dispose() })
</script>

<style scoped>.stock-chart { height:clamp(242px,32vh,360px); min-width:0; width:100%; }</style>
