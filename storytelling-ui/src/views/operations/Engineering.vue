<script setup lang="ts">
import {can} from '@/utils/permission'
import {useOperations,field,pick,type Row} from '@/api/operations'
import Desk from './Desk.vue'
import Grid from './Grid.vue'
const desk=useOperations('mfg/boms'),{rows,items,open,state:s}=desk
const edit=can('erp:mfg:edit')
function release(source?:Row){
  const parts=source?items('parts').filter(r=>r.bom_id===source.id).map(r=>({productId:r.product_id,quantity:r.qty,mode:r.mode})):[{quantity:1,mode:'BUY'}]
  const steps=source?items('steps').filter(r=>r.bom_id===source.id).map(r=>({title:r.title,centerId:r.center_id,minutes:r.minutes})):[{minutes:1}]
  open('发布版本','mfg/boms/release',[pick('productId','产出商品',items('products'))],{productId:source?.product_id,parts,steps},'展开用料会直接领用下级原料；独立生产会生成半成品缺口。新版本不改变已有工单的领料明细。',true)
}
</script>
<template>
  <Desk :desk="desk" title="物料与工艺" subtitle="按产品维护每件用料与工序顺序。展开行可查看每个历史版本的明细。">
    <template v-if="edit" #actions>
      <el-button @click="open('新建工作中心','mfg/centers',[field('name','工作中心名称'),field('capacity','每日产能（分钟）','integer',false,480)])">新建工作中心</el-button>
      <el-button type="primary" :disabled="!items('centers').length" @click="release()">发布物料清单</el-button>
    </template>
    <Grid :rows="rows" :cols="{product_code:'商品编码',product_name:'产出商品',revision:'版本',released:'发布时间',state:'状态'}" empty="先创建工作中心，再发布第一版物料清单">
      <template #detail="{row}"><h3>单位用料</h3><Grid compact :rows="items('parts').filter(p=>p.bom_id===row.id)" :cols="{product_name:'物料',qty:'单耗',mode:'补给方式'}"/>
      <h3>工艺路线</h3><Grid compact :rows="items('steps').filter(p=>p.bom_id===row.id)" :cols="{seq:'工序',title:'步骤',center:'工作中心',minutes:'分钟 / 件'}"/></template>
      <template v-if="edit" #actions="{row}"><el-button link type="primary" @click="release(row)">复制为新版本</el-button></template>
    </Grid>
    <section class="panel"><h3>工作中心</h3><Grid :rows="items('centers')" :cols="{name:'名称',capacity:'产能（分钟 / 天）'}"/></section>
    <template #editor><template v-if="s.wide">
      <h3>每件用料</h3>
      <div v-for="(p,i) in s.draft.parts" :key="i" class="recipe-line">
        <el-select v-model="p.productId" filterable placeholder="物料"><el-option v-for="r in items('products')" :key="r.id" :label="r.name" :value="r.id"/></el-select>
        <el-select v-model="p.mode"><el-option label="采购" value="BUY"/><el-option label="独立生产" value="MAKE"/><el-option label="展开用料" value="EXPLODE"/></el-select>
        <el-input-number v-model="p.quantity" :min="1" :precision="0" controls-position="right" aria-label="单位用量"/>
        <el-button link type="danger" :disabled="s.draft.parts.length===1" @click="s.draft.parts.splice(i,1)">移除</el-button>
      </div>
      <el-button link type="primary" @click="s.draft.parts.push({quantity:1,mode:'BUY'})">＋ 添加物料</el-button>
      <h3 style="margin-top:20px">工艺路线 · 每件分钟数</h3>
      <div v-for="(p,i) in s.draft.steps" :key="i" class="recipe-line">
        <el-input v-model.trim="p.title" :placeholder="'工序 '+(i+1)"/>
        <el-select v-model="p.centerId" filterable placeholder="工作中心"><el-option v-for="r in items('centers')" :key="r.id" :label="r.name" :value="r.id"/></el-select>
        <el-input-number v-model="p.minutes" :min="1" :precision="0" controls-position="right" aria-label="每件分钟数"/>
        <el-button link type="danger" :disabled="s.draft.steps.length===1" @click="s.draft.steps.splice(i,1)">移除</el-button>
      </div>
      <el-button link type="primary" @click="s.draft.steps.push({minutes:1})">＋ 添加工序</el-button>
    </template></template>
  </Desk>
</template>
<style scoped>.recipe-line{display:grid;grid-template-columns:2fr 1.4fr 125px 44px;gap:8px;margin:9px 0;align-items:center}@media(max-width:650px){.recipe-line{grid-template-columns:1fr 1fr;border-bottom:1px solid var(--line);padding-bottom:10px}}</style>
