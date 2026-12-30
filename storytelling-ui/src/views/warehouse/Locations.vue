<script setup lang="ts">
import {ref,computed,onActivated} from 'vue'
import {can} from '@/utils/permission'
import {empty,loadPlaces,save} from './wms'
const places=ref(empty),warehouse=ref<number>(),zone=ref<number>(),code=ref(''),name=ref(''),modal=ref(''),busy=ref(false)
const titles:Record<string,string>={warehouses:'新增仓库',zones:'新增库区',locations:'新增库位'}
const zones=computed(()=>places.value.zones.filter(z=>z.warehouseId===warehouse.value))
async function refresh(){places.value=await loadPlaces();warehouse.value??=places.value.warehouses[0]?.id}
function open(k:string){modal.value=k;name.value=code.value='';zone.value=zones.value[0]?.id}
async function submit(){busy.value=true;try{await save(modal.value,{name:name.value,code:code.value,parentId:modal.value==='zones'?warehouse.value:zone.value});modal.value='';await refresh()}finally{busy.value=false}}
onActivated(refresh)
</script>
<template>
 <section><header class="page-header"><h2>库区与库位</h2><el-button v-if="can('erp:wms:edit')" @click="open('warehouses')">新增仓库</el-button></header>
 <div class="toolbar"><el-select v-model="warehouse" style="width:230px" placeholder="选择仓库"><el-option v-for="w in places.warehouses" :key="w.id" :label="w.name+' · '+w.code" :value="w.id"/></el-select>
 <template v-if="can('erp:wms:edit')"><el-button :disabled="!warehouse" @click="open('zones')">新增库区</el-button><el-button type="primary" :disabled="!zones.length" @click="open('locations')">新增库位</el-button></template></div>
 <el-table :data="zones" empty-text="当前仓库还没有库区"><el-table-column prop="name" label="库区" width="180"/><el-table-column label="库位编码"><template #default="{row}"><div class="bins"><span v-for="b in places.locations.filter(i=>i.zone===row.name && i.warehouseId===warehouse)" :key="b.id">{{b.code}}</span></div></template></el-table-column></el-table>
 <el-dialog :model-value="!!modal" @close="modal=''" :title="titles[modal]" width="440px"><el-form label-position="top" @submit.prevent="submit"><el-form-item v-if="modal==='locations'" label="所属库区"><el-select v-model="zone"><el-option v-for="z in zones" :key="z.id" :label="z.name" :value="z.id"/></el-select></el-form-item><el-form-item v-if="modal!=='zones'" label="编码"><el-input v-model.trim="code" maxlength="60"/></el-form-item><el-form-item v-if="modal!=='locations'" label="名称"><el-input v-model.trim="name" maxlength="80"/></el-form-item><el-button native-type="submit" type="primary" :loading="busy">保存</el-button></el-form></el-dialog></section>
</template>
<style scoped>.bins{display:flex;gap:10px;flex-wrap:wrap}.bins span{padding:6px 12px;background:var(--soft);border:1px solid var(--line);border-radius:6px}</style>
