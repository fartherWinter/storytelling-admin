<script setup lang="ts">
import {computed, onMounted, ref} from 'vue'
import {get} from '@/api/chronos'
import {day, short} from '@/api/operations'
import {dateAt} from '../chronos/demand'
import {compareSchedules,type ScheduleData} from './capacity'

const props = defineProps<{keyword:string}>()
defineEmits<{close:[]}>()
const start = ref(day()), percent = ref(100), center = ref('')
const mode=ref<'capacity'|'joint'>('capacity')
const routing = ref<ScheduleData>(), error = ref(false)
const pair = computed(() => routing.value && compareSchedules(routing.value,start.value,percent.value))
const preview = computed(() => pair.value?.[mode.value])
const shortages = computed(() => new Set(routing.value?.needs.filter(n => n.shortage > 0).map(n => n.job_id)))
const orders = computed(() => (preview.value?.orders ?? []).map(({job,start:from,finish,reason,blocked}) => {
  const due = job.due.slice(0,10)
  const end = finish == null ? undefined : dateAt(start.value,finish)
  const late = end && end > due ? (Date.parse(end) - Date.parse(due)) / 86400000 : 0
  return {job, due, end, late,reason,blocked, from:from == null ? '—' : dateAt(start.value,from)}
}))
const matches = computed(() => orders.value.filter(({job}) =>
  !props.keyword || Object.values(job).some(v => String(v??'').toLowerCase().includes(props.keyword.toLowerCase()))))
const centers = computed(() => [...new Set(preview.value?.loads.map(l => l.center))])
const loads = computed(() => preview.value?.loads.filter(l => !center.value || l.center === center.value))
async function load() {
  error.value = false
  try {
    routing.value = await get<ScheduleData>('/erp/mfg/work-orders/schedule',undefined,true)
    start.value=routing.value.asOf.slice(0,10)
  }
  catch { error.value = true }
}
onMounted(load)
</script>

<template>
  <el-dialog :model-value="true" title="产能试排" width="970px" top="6vh" append-to-body @close="$emit('close')">
    <div class="settings">
      <el-radio-group v-model="mode" aria-label="试排方式">
        <el-radio-button value="capacity">仅看产能</el-radio-button>
        <el-radio-button value="joint">联合试排</el-radio-button>
      </el-radio-group>
      <label>起排日
        <el-date-picker v-model="start" type="date" value-format="YYYY-MM-DD" :clearable="false" :editable="false" style="width:158px"/>
      </label>
      <label>日产能
        <el-radio-group v-model="percent" aria-label="日产能比例">
          <el-radio-button v-for="n in [80,100,120]" :key="n" :value="n">{{n}}%</el-radio-button>
        </el-radio-group>
      </label>
    </div>
    <p class="muted">取数 {{routing?.asOf.replace('T',' ').slice(0,19)}} · 90 个自然日，当前在制工序按整批优先排入，后续工序最早次日开工。试排不修改交期或派工。</p>
    <p v-if="mode==='joint'" class="muted">齐套后开工，逾期未收到货、未放行子计划均待确认。中心每日分钟按设备均分，余数按设备编号分配，停机份额不转移。已绑定设备不可替换；无设备按人工中心排。</p>
    <p v-else class="muted">仅看产能假设物料齐套、设备可用。</p>
    <div v-if="error" role="alert">工艺读取失败。<el-button link type="primary" @click="load">重新读取</el-button></div>
    <div v-else v-loading="!preview" class="output">
      <template v-if="preview">
        <div class="summary">
          <strong>参与试排 {{orders.length}} 单</strong>
          <span>预计延期 {{ orders.filter(o=>o.late).length }} 单</span>
          <span>窗口内未排完 {{ orders.filter(o=>!o.end).length }} 单</span>
          <span>有缺料 {{ orders.filter(o=>shortages.has(o.job.id)).length }} 单</span>
        </div>
        <el-tabs>
          <el-tab-pane label="工单交期">
            <p v-if="keyword" class="muted">仅列出匹配「{{keyword}}」的 {{matches.length}} 单。产能分配和汇总包含全部工单。</p>
            <el-table :data="matches" max-height="320" empty-text="没有符合条件的待排工单">
              <el-table-column label="工单 / 商品" min-width="160">
                <template #default="{row}"><details><summary>{{short(row.job.id)}} · {{row.job.product_name}}</summary>{{row.job.id}}</details></template>
              </el-table-column>
              <el-table-column label="物料" width="94"><template #default="{row}">
                <span v-if="shortages.has(row.job.id)" class="warning">有缺料</span><span v-else>无缺口</span>
              </template></el-table-column>
              <el-table-column prop="due" label="原交期" width="122"/>
              <el-table-column prop="from" label="预计开工" width="122"/>
              <el-table-column prop="end" label="预计完工" width="122"><template #default="{row}">{{row.end||'—'}}</template></el-table-column>
              <el-table-column label="试排结果" min-width="132"><template #default="{row}">
                <span :class="{warning:!row.end||row.late}">{{!row.end?'待确认':row.late?`延期 ${row.late} 天`:'可按期'}}</span>
              </template></el-table-column>
              <el-table-column label="首个阻塞" min-width="166"><template #default="{row}">
                {{row.reason||'—'}}<div v-if="row.blocked&&!row.reason.includes(row.blocked)">{{row.blocked}}</div>
              </template></el-table-column>
            </el-table>
          </el-tab-pane>
          <el-tab-pane label="逐日负荷">
            <el-select v-model="center" aria-label="工作中心" placeholder="全部工作中心" style="width:min(100%,260px);margin-bottom:12px">
              <el-option value="" label="全部工作中心"/>
              <el-option v-for="name in centers" :key="name" :value="name" :label="name"/>
            </el-select>
            <el-table :data="loads" max-height="320" empty-text="窗口内没有安排工序">
              <el-table-column label="日期" width="122"><template #default="{row}">{{dateAt(start,row.day)}}</template></el-table-column>
              <el-table-column prop="center" label="工作中心" min-width="128"/>
              <el-table-column label="已排 / 产能（分钟）" width="172"><template #default="{row}">
                {{row.used}} / {{row.capacity}}
                <meter :value="row.used" :max="row.capacity" aria-label="产能利用率"/>
              </template></el-table-column>
              <el-table-column label="工单 · 工序 · 用时" min-width="252"><template #default="{row}">
                <div v-for="e in row.entries" :key="e.id">{{short(e.id)}} · {{e.seq}} {{e.title}} · {{e.minutes}} 分钟
                  <span v-if="e.device"> · {{e.device}}（第 {{e.offset+1}}–{{e.offset+e.minutes}} 分钟）</span>
                </div>
              </template></el-table-column>
            </el-table>
          </el-tab-pane>
        </el-tabs>
      </template>
    </div>
  </el-dialog>
</template>

<style scoped>
.settings,.settings label,.summary{display:flex;align-items:center;gap:10px 22px;flex-wrap:wrap}
details{overflow-wrap:anywhere}summary{cursor:pointer}
.settings label{gap:10px}.muted{line-height:1.7;overflow-wrap:anywhere}
.summary{padding:12px 16px;background:var(--tint);border-radius:8px;margin-bottom:10px}
.output{min-height:122px}.warning{color:var(--el-color-warning)}meter{display:block;width:90%}
</style>
