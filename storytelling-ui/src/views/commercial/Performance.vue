<script setup lang="ts">
import {onActivated,onDeactivated,ref} from 'vue'
import {useRouter} from 'vue-router'
import {money} from '@/api/trade'
import {get,procurement,punctual,useAction,csv,type Performance,type Award} from '@/api/commercial'
import Awards from './Awards.vue'
import './commercial.css'

const {run,saving}=useAction(),router=useRouter()
const items=ref<Performance[]>([]),keyword=ref(''),selected=ref<Performance>(),history=ref<Award[]>([])
function load(){
  run(async()=>{items.value=await get<Performance[]>(procurement+'/performance',{keyword:keyword.value})})
}
function view(row:Performance){
  run(async()=>{
    history.value=await get<Award[]>(procurement+'/contracts',{supplierId:row.supplierId})
    selected.value=row
  })
}
function download(){
  csv('供应商绩效',[['供应商','编码','采购单','准时单','纳入统计','准时率','入库','退货','净采购金额'],
    ...items.value.map(i=>[i.supplierName,i.supplierCode,i.orders,i.onTime,i.assessed,punctual(i),i.received,i.returned,i.posted])])
}
onActivated(load)
onDeactivated(()=>{selected.value=undefined})
</script>
<template>
  <section class="page commercial" data-testid="commercial-performance">
    <header class="page-header"><h2>供应商绩效</h2>
      <div class="commercial-cells"><el-button :disabled="items.length===0" @click="download">导出当前结果</el-button>
        <el-button type="primary" @click="router.push('/procurement/rfqs')">询价与定标</el-button></div>
    </header>
    <form class="toolbar" @submit.prevent="load">
      <el-input v-model="keyword" placeholder="搜索供应商名称或编码" clearable @clear="load"/>
      <el-button native-type="submit" :loading="saving">查询</el-button>
      <span class="muted">按净采购金额排序，最多显示 100 家。</span>
    </form>
    <el-table :data="items" empty-text="没有匹配的供应商">
      <el-table-column label="供应商" min-width="165"><template #default="{row}">
        {{row.supplierName}}<span class="commercial-secondary">{{row.supplierCode}}</span>
      </template></el-table-column>
      <el-table-column label="采购单" prop="orders" align="right" width="94"/>
      <el-table-column label="准时率" min-width="135"><template #default="{row}">
        <b>{{punctual(row)}}</b>
        <span class="commercial-secondary">{{row.assessed?`${row.onTime} / ${row.assessed} 单`:'暂无到期样本'}}</span>
      </template></el-table-column>
      <el-table-column label="收货数量" prop="received" min-width="110" align="right"/>
      <el-table-column label="退货数量" prop="returned" min-width="110" align="right"/>
      <el-table-column label="净采购金额" min-width="130" align="right"><template #default="{row}">{{money(row.posted)}}</template></el-table-column>
      <el-table-column label="操作" width="108" fixed="right"><template #default="{row}">
        <el-button link type="primary" @click="view(row)">采购合同</el-button>
      </template></el-table-column>
    </el-table>
    <p class="muted">准时率 = 按期完成单数 ÷（已完成单数 + 已逾期未完成单数）。已关闭采购单不参与准时率计算。</p>
    <el-drawer :model-value="!!selected" :title="selected?.supplierName+' · 采购合同'" class="commercial-sheet" size="620px" @close="selected=undefined">
      <Awards :items="history"/>
    </el-drawer>
  </section>
</template>
