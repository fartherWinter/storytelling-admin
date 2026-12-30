<script setup lang="ts">
import {ref} from 'vue'
import {amount,labels,permitted,read,useBooks,type Row} from '@/api/accounting'
import AccountingPage from './AccountingPage.vue'
const {settings,data,period,error,loading,saving,load,send}=useBooks(['budgets'],()=>read('budgets'))
const form=ref<Row>({}),dialog=ref('')
function start(action:string,row?:Row){
  dialog.value=action
  form.value=action==='CREATE'?{period:period.value,department:'',project:'',account:'6602'}:
    {budgetId:row?.budget_id||row?.id,action,ref:row?.ref||'',note:''}
}
async function save(){if(await send(dialog.value==='CREATE'?'budgets':'budgets/action',form.value))dialog.value=''}
</script>
<template>
  <AccountingPage :settings="settings" :loading="loading" :error="error" @reload="load">
    <template #actions><el-button v-if="permitted('control')" type="primary" @click="start('CREATE')">编制预算</el-button></template>
    <p class="finance-hint">按年度或月份、部门、项目、科目分别控制。可用额度 = 预算 − 尚未执行的占用 − 已执行。报销关联预算后使用同一额度。</p>
    <el-table :data="data.budgets" empty-text="尚未编制预算">
      <el-table-column prop="id" label="编号" width="65"/><el-table-column prop="period" label="预算期" width="100"/>
      <el-table-column prop="department" label="部门" min-width="112"/><el-table-column prop="project" label="项目" min-width="108"/>
      <el-table-column prop="account" label="科目" width="80"/>
      <el-table-column v-for="(name,k) in {quota:'预算',reserved:'占用',spent:'执行',available:'可用'}" :key="k" :label="name" min-width="100" align="right">
        <template #default="{row}">{{amount(row[k])}}</template>
      </el-table-column>
      <el-table-column v-if="permitted('control')" label="操作" width="130" fixed="right"><template #default="{row}">
        <el-button v-for="a in ['RESERVE','ADJUST']" :key="a" link type="primary" @click="start(a,row)">{{labels[a]}}</el-button>
      </template></el-table-column>
    </el-table>
    <h3>未完成占用</h3>
    <el-table :data="data.commitments"><el-table-column prop="ref" label="占用单号" min-width="168"/><el-table-column prop="budget_id" label="预算编号"/>
      <el-table-column prop="amount" label="原占用"/><el-table-column prop="spent" label="已执行"/>
      <el-table-column label="剩余"><template #default="{row}">{{amount(row.amount-row.spent)}}</template></el-table-column>
      <el-table-column v-if="permitted('control')" label="操作" width="130" fixed="right"><template #default="{row}">
        <span v-if="row.ref.toUpperCase().startsWith('OPS:')">由报销单处理</span>
        <template v-else><el-button v-for="a in ['EXECUTE','RELEASE']" :key="a" link type="primary" @click="start(a,row)">{{labels[a]}}</el-button></template>
      </template></el-table-column>
    </el-table>
    <h3>变更记录</h3>
    <el-table :data="data.logs"><el-table-column prop="created_at" label="时间" min-width="176"/><el-table-column prop="budget_id" label="预算编号" width="98"/>
      <el-table-column prop="ref" label="占用单号" min-width="140"/><el-table-column label="操作"><template #default="{row}">{{labels[row.action]}}</template></el-table-column>
      <el-table-column prop="amount" label="金额"/><el-table-column prop="note" label="说明" min-width="135"/></el-table>
    <el-dialog v-if="dialog" :model-value="true" class="finance-dialog" append-to-body :title="labels[dialog]+'预算'" width="min(470px,96vw)" @close="dialog=''">
      <el-form label-position="top">
        <template v-if="dialog==='CREATE'">
          <el-form-item label="预算期（年或年-月）"><el-input v-model.trim="form.period" placeholder="2026 或 2026-12"/></el-form-item>
          <el-form-item label="部门"><el-input v-model.trim="form.department"/></el-form-item>
          <el-form-item label="项目（选填）"><el-input v-model.trim="form.project"/></el-form-item>
          <el-form-item label="科目"><el-select v-model="form.account" filterable><el-option v-for="a in settings.accounts" :key="a.code" :label="a.code+' '+a.name" :value="a.code"/></el-select></el-form-item>
        </template>
        <el-form-item v-if="dialog==='RESERVE'" label="占用单号"><el-input v-model.trim="form.ref" maxlength="100"/></el-form-item>
        <el-form-item v-if="dialog!=='RELEASE'" :label="dialog==='ADJUST'?'调增为正，调减为负':'金额（元）'"><el-input-number v-model="form.amount" :controls="false" :precision="2"/></el-form-item>
        <p v-else>释放 {{form.ref}} 全部未执行的占用额度。</p>
        <el-form-item v-if="dialog==='ADJUST'" label="调整原因"><el-input v-model.trim="form.note" maxlength="200"/></el-form-item>
      </el-form>
      <template #footer><el-button @click="dialog=''">取消</el-button><el-button type="primary" :loading="saving" @click="save">确认{{labels[dialog]}}</el-button></template>
    </el-dialog>
  </AccountingPage>
</template>
