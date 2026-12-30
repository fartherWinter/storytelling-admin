<script setup lang="ts">
import {can} from '@/utils/permission'
import {money,names} from '@/api/trade'
import type {Award} from '@/api/commercial'
defineProps<{items:Award[]}>()
</script>
<template>
  <div>
    <p v-if="!items.length" class="muted">暂无定标采购合同</p>
    <article v-for="item in items" :key="item.orderId" class="commercial-block">
      <div class="commercial-cells"><b>{{item.contractNo}}</b><b>{{money(item.total)}}</b></div>
      <p>{{item.supplierName}} · {{item.productName}} · {{item.quantity}} × {{money(item.price)}}</p>
      <div class="commercial-cells">
        <router-link v-if="can('erp:purchase:list')" :to="{path:'/trade/purchases',query:{orderId:item.orderId}}">{{item.orderNo}}</router-link>
        <span v-else>{{item.orderNo}}</span>
        <span>{{names[item.state]}} · 交付 {{item.deliveryOn}}</span>
      </div>
      <p class="muted">收货 {{item.fulfilled}} · 退货 {{item.returned}} · 净履约 {{money(item.posted)}} · 实付 {{money(item.settled)}}</p>
      <span class="commercial-secondary">{{item.rfqNo}} · 定标原因：{{item.reason}}</span>
    </article>
  </div>
</template>
