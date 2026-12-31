<template>
  <section class="app-main">
    <router-view v-slot="{ Component, route }">
      <el-button v-if="sources[route.query.from]" class="return-source" link type="primary" @click="$router.back()">
        返回{{sources[route.query.from]}}
      </el-button>
      <keep-alive :key="String(route.meta.userId)+route.meta.grants" exclude="VideoConference" :max="12">
        <component :is="Component" :key="route.path" />
      </keep-alive>
    </router-view>
  </section>
</template>

<script setup>
const sources={stock:'库存预警',risk:'经营推演',plan:'生产计划',account:'往来对账',cost:'存货成本与毛利',period:'月结检查',cash:'资金与核销'}
</script>

<style scoped>
.app-main { padding: 32px clamp(24px,2.65vw,50px); min-width: 0; max-width: 1790px; margin: auto; }
.return-source{margin-bottom:12px;min-height:36px}
@media (max-width: 760px) { .app-main { padding: 18px 16px 30px; } }
</style>
