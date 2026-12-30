<script setup lang="ts">
import {useRoute} from 'vue-router'
import {Refresh} from '@element-plus/icons-vue'
import type {Settings} from '@/api/accounting'
import './finance.css'
defineProps<{settings:Settings;loading:boolean;error:string;historic?:boolean}>()
const period=defineModel<string>('period')
const emit=defineEmits<{reload:[]}>()
const route=useRoute()
</script>
<template>
  <section class="page finance">
    <header class="page-header">
      <div><h2>{{route.meta.title}}</h2>
        <small v-if="settings.book.name">{{settings.book.name}} · {{settings.book.currency}} · 当前期间 {{settings.book.period}}</small>
      </div>
      <div class="finance-tools">
        <el-select v-if="historic&&settings.book.period" v-model="period" aria-label="查看期间" @change="emit('reload')">
          <el-option v-for="p in settings.periods" :key="p.period" :value="p.period" :label="p.period+(p.closed_at?' 已结账':'')"/>
        </el-select>
        <el-button :icon="Refresh" :loading="loading" @click="emit('reload')">刷新</el-button>
        <slot name="actions"/>
      </div>
    </header>
    <el-alert v-if="error" :title="error" type="error" :closable="false"/>
    <p v-if="!loading&&!settings.book.period&&!['/accounting/book','/accounting/budgets'].includes(route.path)" class="finance-hint">
      尚未启用账套。请财务主管先在「账套与期初」核对库存成本、往来和资金余额。
    </p>
    <div v-else v-loading="loading" class="finance-content"><slot/></div>
  </section>
</template>
