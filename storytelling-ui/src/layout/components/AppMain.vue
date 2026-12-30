<template>
  <section class="app-main">
    <router-view v-slot="{ Component, route }">
      <keep-alive :key="String(route.meta.userId)+route.meta.grants" exclude="VideoConference" :max="12">
        <component :is="Component" :key="route.path" />
      </keep-alive>
    </router-view>
  </section>
</template>

<script setup>
// AppMain组件，用于显示路由页面内容
</script>

<style scoped>
.app-main { padding: 32px clamp(24px,2.65vw,50px); min-width: 0; max-width: 1790px; margin: auto; }
@media (max-width: 760px) { .app-main { padding: 18px 16px 30px; } }
</style>
