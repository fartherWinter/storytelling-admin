<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { get } from '@/api/chronos'
import { can } from '@/utils/permission'
import type { Alert } from './queues'

const props=defineProps<{item:Alert}>()
const positions=ref<{id:number; name:string; available:number}[]>([])
const peak=computed(()=>Math.max(1,...positions.value.map(p=>p.available)))
const gap=computed(()=>props.item.level==='HIGH'?props.item.available-props.item.maxStock:props.item.minStock-props.item.available)
const error=ref(false)
let version=0
async function load(){
  const v=++version
  positions.value=[]
  error.value=false
  try{
    const list=await get<typeof positions.value>('/erp/workbench/positions',{productId:props.item.productId},true)
    if(v===version)positions.value=list
  }catch{if(v===version)error.value=true}
}
watch(()=>props.item,load,{immediate:true})
</script>
<template>
  <div class="item-head">
    <div><h3>{{ item.productName }}</h3><small>{{ item.productCode }}　/　{{ item.warehouseName }}</small></div>
    <router-link :to="{path:'/erp/chronos',query:{product:item.productId,tab:'history',version:item.revision}}">查看流水 ↗</router-link>
  </div>
  <section>
    <span class="muted">可用库存</span>
    <div class="balance"><strong>{{ item.available }}</strong>{{ item.unit }}
      <b :class="{high:item.level==='HIGH'}">{{ gap ? (item.level==='HIGH'?'高于上限':'低于下限') + ` ${gap} ${item.unit}` : (item.level==='HIGH'?'达到上限':'达到下限') }}</b>
    </div>
    <dl>
      <dt>账面数量</dt><dd>{{ item.quantity }} {{ item.unit }}</dd>
      <dt>锁定数量</dt><dd>{{ item.lockedQuantity }} {{ item.unit }}</dd>
      <dt>预警区间</dt><dd>{{ item.minStock }} – {{ item.maxStock }} {{ item.unit }}</dd>
    </dl>
  </section>
  <section>
    <b>各仓可用量</b>
    <el-button v-if="error" link type="primary" @click="load">读取失败，重试</el-button>
    <div v-for="p in positions" :key="p.id" class="position">
      <span>{{ p.name }}</span><div><i :style="{width:Math.max(0,p.available/peak*100)+'%'}"/></div><b>{{ p.available }} {{ item.unit }}</b>
    </div>
  </section>
  <div class="actions">
    <el-button type="primary" @click="$router.push({path:'/erp/planning',query:{from:'stock',product:item.productId,[item.level==='HIGH'?'source':'target']:item.warehouseId}})">
      {{can('erp:planning:run')?(item.level==='HIGH'?'推演调出方案':'推演补货方案'):'查看补货计划'}}
    </el-button>
    <el-button v-if="can('erp:purchase:request') && item.level==='LOW'" @click="$router.push({
      path:'/trade/purchases',query:{productId:item.productId,warehouseId:item.warehouseId,quantity:Math.max(1,gap)}
    })">发起采购需求</el-button>
  </div>
</template>
<style scoped>
section{border-top:1px solid var(--line);padding:21px 0 23px}
.balance,.position{display:flex;align-items:center;gap:10px}
.balance{color:var(--slate);margin:7px 0 20px;font-size:13px}
.balance strong{font-size:34px;color:var(--ink);line-height:1.22}
.balance b{color:#bc420b;margin-left:auto}.balance .high{color:var(--slate)}
.position{margin-top:20px;font-size:13px}.position span{min-width:46px;max-width:38%}
.position div{height:8px;flex:1;min-width:16px;background:var(--soft);border-radius:6px}
i{display:block;background:#6279ee;height:100%;border-radius:inherit}
.position b{min-width:74px;text-align:right}
</style>
