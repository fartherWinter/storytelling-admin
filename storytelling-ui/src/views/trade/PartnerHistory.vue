<script setup lang="ts">
import { money, names, type History } from '@/api/trade'
defineProps<{data:History;purchase:boolean}>()
defineEmits<{open:[id:string]}>()
</script>
<template>
  <div class="partner-stats">
    <span>已确认订单 <strong>{{data.stats.orders}}</strong></span>
    <span>{{purchase?'净采购':'净销售'}} <strong>{{money(data.stats.net)}}</strong></span>
    <span>按期履约率 <strong>{{data.stats.assessed?`${(100*data.stats.onTime/data.stats.assessed).toFixed(1)}%`:'—'}}</strong></span>
  </div>
  <p class="muted">按期完成 {{data.stats.onTime}} 单，已完成及逾期未完成 {{data.stats.assessed}} 单。下表为最近 20 条商品价格。</p>
  <el-table :data="data.lines" empty-text="尚无交易记录">
    <el-table-column label="订单号" min-width="188">
      <template #default="{row}"><el-button link type="primary" @click="$emit('open',row.id)">{{row.orderNo}}</el-button></template>
    </el-table-column>
    <el-table-column label="交付日" prop="deliveryOn" width="110"/>
    <el-table-column label="商品" prop="productName" min-width="140"/>
    <el-table-column label="单价" align="right" width="108"><template #default="{row}">{{money(row.price)}}</template></el-table-column>
    <el-table-column label="履约 / 退货" width="105" align="right"><template #default="{row}">{{row.fulfilled}} / {{row.returned}}</template></el-table-column>
    <el-table-column label="状态" width="104"><template #default="{row}">{{names[row.state]}}</template></el-table-column>
  </el-table>
</template>
<style scoped>
.partner-stats{display:flex;gap:22px;flex-wrap:wrap;align-items:center}
.partner-stats strong{color:var(--el-color-primary);font-size:17px;margin-left:4px}
</style>
