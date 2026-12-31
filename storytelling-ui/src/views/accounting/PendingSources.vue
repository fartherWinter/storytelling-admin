<script setup lang="ts">
import {ref} from 'vue'
import {can} from '@/utils/permission'
import {read,amount,permitted} from '@/api/accounting'
import {readError} from '@/utils/feedback'
type Pending={kind:string;document:string;orderId?:string;orderNo?:string;quantity?:number;amount?:number}
const rows=ref<Pending[]>([]),loading=ref(false),error=ref(''),visible=ref(false)
async function show(){
  visible.value=true;loading.value=true;error.value=''
  try{rows.value=await read<Pending[]>('pending-sources')}
  catch(e){error.value=readError(e)}
  finally{loading.value=false}
}
</script>
<template>
  <el-button v-if="permitted('cost')&&can('erp:settlement:list')" @click="show">定位待同步来源</el-button>
  <el-drawer v-model="visible" title="待同步库存与原单收付" size="min(760px,100vw)" append-to-body>
    <div v-if="error" role="alert">{{error}} <el-button @click="show">重试</el-button></div>
    <el-table v-else :data="rows" v-loading="loading" empty-text="无待同步记录">
      <el-table-column prop="kind" label="类型" width="64"/>
      <el-table-column label="原单" min-width="185"><template #default="{row}">
        <router-link v-if="row.orderId" :to="{path:'/trade/settlements',query:{orderId:row.orderId,from:$route.path.endsWith('periods')?'period':'cost'}}" @click="visible=false">{{row.orderNo}}</router-link>
        <span v-else>非采销流水</span>
      </template></el-table-column>
      <el-table-column prop="document" label="库存业务号 / 收付编号" min-width="210"/>
      <el-table-column label="库存变动 / 收付金额" min-width="154"><template #default="{row}">{{row.quantity??'¥'+amount(row.amount)}}</template></el-table-column>
    </el-table>
    <p>在「存货成本与毛利」核对后手动同步，再刷新月结检查。</p>
    <router-link v-if="$route.path.endsWith('periods')" to="/accounting/cost?from=period" @click="visible=false">查看成本与同步</router-link>
  </el-drawer>
</template>
