<script setup lang="ts">
import {ref,watch} from 'vue'
import {amount,read,permitted} from '@/api/accounting'
import {readError} from '@/utils/feedback'
type Evidence={entry:string;event:string;document?:string;original?:string;source:string;cashId?:string;quantity:number;amount:number;
  cost?:number;period?:string;voucher?:number;cashVoucher?:number;debit?:number;credit?:number;difference?:number;state:string}
type Trace={number:string;kind:string;state:string;fulfilled:number;settled:number;balance:number;fulfillmentDifference:number;settlementDifference:number;difference?:number;rows:Evidence[]}
const props=defineProps<{id:string;posted:number;settled:number}>()
const source=ref<Trace>(),error=ref(''),loading=ref(false)
const events:Record<string,string>={FULFILL:'履约',RETURN:'退货',SETTLE:'核销',REFUND:'退款'}
async function load(){
  loading.value=true;error.value='';source.value=undefined
  try{source.value=await read<Trace>('sources/'+props.id)}
  catch(e){error.value=readError(e)}
  finally{loading.value=false}
}
watch(()=>[props.posted,props.settled],load,{immediate:true})
</script>
<template>
  <section v-loading="loading" class="trace">
    <div v-if="error" role="alert">{{error}} <el-button @click="load">重试</el-button></div>
    <template v-if="source">
      <h3>库存与制证 · {{source.state}}</h3>
      <p>流水净履约 {{amount(source.fulfilled)}} · 净核销 {{amount(source.settled)}} · 凭证与流水差额 {{amount(source.difference)}}</p>
      <p>原单减流水：履约 {{amount(source.fulfillmentDifference)}} · 核销 {{amount(source.settlementDifference)}}</p>
      <p v-if="source.state==='未开账'">尚未启用账套，先核对期初。历史来源不会重复制证。</p>
      <p v-if="source.state==='确有差异'">核对原单金额、库存变动与凭证借贷，请财务复核。</p>
      <p v-if="source.state==='待同步'">请在 <router-link to="/accounting/cost">存货成本与毛利</router-link> 核对待同步流水{{permitted('sync')?'并手动同步':'，交有权限的会计同步'}}。</p>
      <details v-for="r in source.rows" :key="r.document||r.entry">
        <summary>{{events[r.event]}} · {{amount(r.amount)}} 元 · {{r.state}} · {{r.document||r.entry}}</summary>
        <div v-if="r.document">库存 {{r.quantity}} 件 · 计价成本 {{amount(r.cost)}} 元 <span v-if="r.original">· 原收发 {{r.original}}</span></div>
        <div v-if="r.cashId">资金单 {{r.cashId}} · 即时过账凭证 {{r.cashVoucher||'—'}}。分摊按该资金单合计核对，不重复计现金。</div>
        <div>来源 {{r.source||'缺少流水'}} · 期间 {{r.period||'—'}} · 凭证 {{r.voucher??(r.cashId?'多次分摊，无法唯一匹配':'—')}}</div>
        <div>借 {{amount(r.debit)}} · 贷 {{amount(r.credit)}} · 往来差额 {{amount(r.difference)}}</div>
      </details>
      <small>正数增加原应收或应付，负数冲减。横线表示无可比金额。</small>
    </template>
  </section>
</template>
<style scoped>
.trace{overflow-wrap:anywhere;line-height:1.65;margin:12px 0}.trace details{border-top:1px solid var(--line);padding:9px 0}
summary{cursor:pointer;color:var(--brand)}
</style>
