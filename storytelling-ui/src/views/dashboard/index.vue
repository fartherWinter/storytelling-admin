<template>
  <section class="chronos">
    <header class="ch-heading"><div><small>STORYTELLING</small><h2>我的工作台</h2></div></header>
    <article v-if="can('workflow:transfer:review')" class="ch-panel">
      <div class="ch-row">
        <strong>待我复核的调拨 · {{ waiting ?? '—' }}</strong>
        <el-button type="primary" @click="$router.push('/workflow/transfers')">查看任务</el-button>
      </div>
    </article>
    <article class="ch-panel">
      <h3>业务入口</h3>
      <div class="ch-row" v-for="entry in entries" :key="entry.path">
        <strong>{{ entry.title }}</strong>
        <el-button @click="$router.push(entry.path)">进入</el-button>
      </div>
      <p v-if="!entries.length">请从左侧菜单选择业务。</p>
    </article>
  </section>
</template>
<script setup>
import { computed, ref, onActivated } from 'vue'
import { can } from '@/utils/permission'
import { get, reviewUrl } from '@/api/chronos'
import '../chronos/workspace.css'
const waiting = ref()
onActivated(async () => {
  if (!can('workflow:transfer:review')) return
  try {
    const inbox = await get(`${reviewUrl}/inbox`)
    waiting.value = inbox.filter(row => row.state === 'PENDING').length
  } catch { waiting.value = undefined }
})
const entries = computed(()=>[
  { path:'/erp/chronos', title:'经营时间机', permission:'erp:inventory:list' },
  { path:'/erp/customer', title:'客户管理', permission:'erp:customer:list' },
  { path:'/erp/product', title:'商品管理', permission:'erp:product:list' },
  { path:'/erp/supplier', title:'供应商管理', permission:'erp:supplier:list' },
  { path:'/workflow/admin', title:'流程审批', permission:'workflow:approval:use' },
  { path:'/system/users', title:'用户管理', permission:'system:user:list' },
  { path:'/system/roles', title:'角色管理', permission:'system:role:list' },
  { path:'/report/center', title:'报表中心', permission:'report:center:view' },
  { path:'/conference/create', title:'会议', permission:'conference:room:view' }
].filter(entry=>can(entry.permission)))
</script>
