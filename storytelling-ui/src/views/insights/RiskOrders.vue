<script setup lang="ts">
import { computed, ref } from 'vue'
import { can } from '@/utils/permission'
import { compareRisks, type Result } from './projection'

const props = defineProps<{ base:Result; stress?:Result }>()
const keyword = ref(''), status = ref('')
const orders = computed(() => compareRisks(props.base, props.stress))
const groups = computed(() => [...new Set(orders.value.map(o => o.status))])
const filtered = computed(() => orders.value.filter(o =>
  (!status.value || o.status === status.value) && o.code.toLowerCase().includes(keyword.value.toLowerCase())))
</script>

<template>
  <div class="toolbar">
    <el-input v-model.trim="keyword" clearable placeholder="搜索风险单号" aria-label="搜索风险单号" style="width:min(100%,300px)"/>
    <el-select v-if="stress" v-model="status" aria-label="情景归属" placeholder="全部情景" style="width:155px">
      <el-option value="" label="全部情景"/>
      <el-option v-for="g in groups" :key="g" :label="g" :value="g"/>
    </el-select>
    <span class="muted">匹配 {{ filtered.length }} 单 · 基线 {{ base.delayed }} 单<span v-if="stress"> / 压力 {{ stress.delayed }} 单</span></span>
  </div>
  <p v-if="base.delayed > base.risks.length || (stress && stress.delayed > stress.risks.length)" class="notice">
    每个情景最多列出 100 个单号。清单不全时，未列出的单据是否有风险仍待核实。
  </p>
  <el-table :data="filtered" max-height="450" :empty-text="orders.length ? '没有匹配的单据' : '当前没有预计缺料的工单或销售单'">
    <el-table-column label="风险单号" min-width="174">
      <template #default="{row}">
        <router-link v-if="row.sale && can('erp:sales:list')" :to="{path:'/trade/sales',query:{keyword:row.code}}">{{ row.code }}</router-link>
        <router-link v-else-if="!row.sale && can('erp:mfg:plan')" :to="{path:'/mfg/plans',query:{keyword:row.code}}">{{ row.code }}</router-link>
        <span v-else>{{ row.code }}</span>
      </template>
    </el-table-column>
    <el-table-column label="单据" width="82"><template #default="{row}">{{ row.sale ? '销售单' : '工单' }}</template></el-table-column>
    <el-table-column v-if="stress" prop="status" label="情景归属" width="118"/>
  </el-table>
  <p class="muted">单号按情景去重。点击可查有权限的当前单据，单据状态可能已发生变化。</p>
</template>

<style scoped>
a{color:var(--brand);overflow-wrap:anywhere}.notice{color:var(--el-color-warning)}
</style>
