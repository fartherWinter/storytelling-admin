<script setup lang="ts">
import {ref,onMounted} from 'vue'
import {get} from '@/api/chronos'
import type {Need,Row,WorkOrder} from '@/api/operations'
import {readError} from '@/utils/feedback'
const props=defineProps<{id:string}>()
type Detail={job:WorkOrder;needs:Need[];reports:Row[];moves:Row[]}
const detail=ref<Detail>(),error=ref(''),loading=ref(false),readAt=ref('')
async function load(){
  error.value='';loading.value=true
  try{
    detail.value=await get<Detail>('/erp/mfg/work-orders/'+props.id,undefined,true)
    readAt.value=new Date().toLocaleString('zh-CN',{hour12:false})
  }
  catch(e){error.value=readError(e)}
  finally{loading.value=false}
}
onMounted(load)
</script>
<template>
  <div class="order-history" v-loading="loading">
    <div v-if="error" role="alert">{{error}} <el-button @click="load">重试</el-button></div>
    <slot v-else-if="detail" v-bind="detail" :readAt="readAt" :reload="load"/>
  </div>
</template>
<style scoped>
.order-history{min-height:58px;max-width:calc(100vw - 80px);overflow-wrap:anywhere}
</style>
