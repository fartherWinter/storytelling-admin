<script setup lang="ts">
import { Refresh, Search } from '@element-plus/icons-vue'
import type { OperationsDesk } from '@/api/operations'
const props=defineProps<{desk:OperationsDesk,title:string,subtitle:string,search?:string}>()
const s=props.desk.state
</script>
<template>
  <section class="page ops">
    <header class="page-header">
      <div><h2>{{title}}</h2><p class="muted">{{subtitle}}</p></div>
      <div class="ops-actions"><el-button :icon="Refresh" :loading="s.loading" @click="desk.load()">刷新</el-button><slot name="actions"/></div>
    </header>
    <div class="toolbar">
      <el-input v-model.trim="s.search" :placeholder="search||'按名称、编号搜索'" :prefix-icon="Search" clearable style="width:min(330px,100%)" @input="desk.search(1,250)" @keyup.enter="desk.search()"/>
      <slot name="filters"/>
      <el-button v-if="s.scope" @click="s.status='';s.search='';desk.search()">清空筛选</el-button>
      <span class="muted">共 {{s.scope?s.total:desk.rows.value.length}} 条</span>
    </div>
    <el-alert v-if="s.error" type="error" :title="s.error" :closable="false"/>
    <section v-else v-loading="s.loading||s.optionsBusy">
      <slot/>
      <el-pagination v-if="s.scope&&s.total>15" :current-page="s.page" :page-size="15" :total="s.total" layout="prev,pager,next" :pager-count="5" @current-change="desk.search($event)"/>
    </section>
    <el-dialog v-if="s.dialog" :model-value="true" :title="s.dialog" :width="s.wide?'850px':'500px'" top="4vh" append-to-body :close-on-click-modal="false" :show-close="!s.saving" :close-on-press-escape="!s.saving" @close="s.dialog=''">
      <el-form label-position="top" class="ops-form" :disabled="s.saving" @submit.prevent="desk.submit">
        <p v-if="s.hint" class="ops-note" style="overflow-wrap:anywhere">{{s.hint}}</p>
        <el-form-item v-for="f in s.fields" :key="f.key" :data-field="f.key" :error="s.invalid===f.key&&!s.draft[f.key]?'请填写'+f.label:''" :label="f.label+(f.optional?'（选填）':'')" :required="!f.optional">
          <el-select v-if="f.type==='choice'" v-model="s.draft[f.key]" :placeholder="'请选择'+f.label" :clearable="f.optional" filterable>
            <el-option v-for="item in f.choices" :key="item.id" :value="item.id" :label="item.name" />
          </el-select>
          <el-input-number v-else-if="f.type==='integer'||f.type==='money'" v-model="s.draft[f.key]" :precision="f.type==='integer'?0:2" :min="f.min??(f.type==='money'?0:1)" controls-position="right"/>
          <el-date-picker v-else-if="f.type==='date'" v-model="s.draft[f.key]" type="date" value-format="YYYY-MM-DD" placeholder="选择日期"/>
          <el-date-picker v-else-if="f.type==='time'" v-model="s.draft[f.key]" type="datetime" format="YYYY-MM-DD HH:mm" value-format="YYYY-MM-DDTHH:mm" placeholder="选择日期和时间"/>
          <el-input v-else v-model.trim="s.draft[f.key]" maxlength="200" :placeholder="'请输入'+f.label"/>
        </el-form-item>
        <slot name="editor"/>
      </el-form>
      <template #footer><el-button :disabled="s.saving" @click="s.dialog=''">取消</el-button><el-button type="primary" :loading="s.saving" @click="desk.submit">{{s.dialog}}</el-button></template>
    </el-dialog>
  </section>
</template>
<style>
.ops .page-header p{margin:6px 0 0;line-height:1.6;max-width:680px}.ops-actions,.ops .line{display:flex;align-items:center;flex-wrap:wrap;gap:9px}.ops-actions .el-button+.el-button,.ops .line .el-button+.el-button{margin:0}
.ops .panel{margin-top:20px}.ops h3,.ops-form h3{margin:0 0 12px}.ops .panel>p{line-height:1.6;color:var(--slate)}.ops .status-chip{white-space:nowrap}.ops .status-chip[data-state="DONE"],.ops .status-chip[data-state="ACTIVE"],.ops .status-chip[data-state="READY"],.ops .status-chip[data-state="CLOSED"],.ops .status-chip[data-state="APPROVED"]{color:#17765b}
.ops .status-chip[data-state="DOWN"],.ops .status-chip[data-state="QUARANTINE"],.ops .status-chip[data-state="REJECTED"]{color:#b45114}.ops-form .el-form-item{margin-bottom:14px}.ops-form .el-input-number,.ops-form .el-date-editor,.ops-form .el-select{width:100%}.ops-form{max-height:63vh;overflow:auto;padding:1px 5px 5px 1px}.ops-note{background:var(--soft);color:var(--ink);line-height:1.7;margin:0 0 18px;padding:12px;border-radius:8px}.ops .el-table .el-button+.el-button{margin-left:8px}.ops .money{font-variant-numeric:tabular-nums}.ops .warn{color:#b45114}.ops .detail{background:var(--soft);padding:18px;border-radius:8px;margin:2px 2px 14px}.ops .detail h3:not(:first-child){margin-top:20px}.ops .el-table__expanded-cell{padding:0!important}.ops .el-pagination{margin-top:14px}.ops .el-tabs__nav-wrap:after{height:1px}.ops .el-table{width:100%}
</style>
