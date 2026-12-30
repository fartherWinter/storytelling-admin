<script setup lang="ts">
import {ref} from 'vue'
import {labels,permitted,read,useBooks,type Row} from '@/api/accounting'
import AccountingPage from './AccountingPage.vue'
const {settings,data,error,loading,saving,load,send}=useBooks(['assets'],()=>read('fixed-assets'))
const form=ref<Row>({}),dialog=ref('')
function start(action:string,row?:Row){
  dialog.value=action
  form.value=action==='BUY'?{date:settings.value.book.period+'-01',months:12,residual:0}:
    {assetId:row?.id,action,keeper:row?.keeper,department:row?.department,proceeds:0,note:''}
}
async function save(){if(await send(dialog.value==='BUY'?'fixed-assets':'fixed-assets/action',form.value))dialog.value=''}
</script>
<template>
  <AccountingPage :settings="settings" :loading="loading" :error="error" @reload="load">
    <template #actions><template v-if="permitted('maintain')&&settings.book.period">
      <el-button :loading="saving" @click="send('fixed-assets/depreciate',settings.book.period,'当期应提折旧已入账')">计提本月折旧</el-button>
      <el-button type="primary" @click="start('BUY')">登记购置</el-button>
    </template></template>
    <div class="finance-hint">按银行存款购置入账，次月起按直线法计提折旧。处置前须先完成当月折旧。</div>
    <el-table :data="data.assets">
      <el-table-column prop="code" label="编号" min-width="110"/><el-table-column prop="name" label="资产" min-width="137"/>
      <el-table-column prop="department" label="部门" min-width="105"/><el-table-column prop="keeper" label="领用人" min-width="88"/>
      <el-table-column prop="acquired_on" label="购置日" width="120"/><el-table-column prop="months" label="月数" width="68"/>
      <el-table-column prop="original_value" label="原值" min-width="105"/><el-table-column prop="residual" label="残值"/>
      <el-table-column prop="accumulated" label="累计折旧" min-width="104"/><el-table-column prop="carrying" label="账面净值" min-width="100"/>
      <el-table-column label="状态 / 操作" width="208" fixed="right"><template #default="{row}">
        <span v-if="row.status==='DISPOSED'">已处置</span>
        <template v-else-if="permitted('maintain')"><el-button v-for="a in ['ASSIGN','TRANSFER','COUNT','DISPOSE']" :key="a" link type="primary" @click="start(a,row)">{{a==='TRANSFER'?'调拨':labels[a]}}</el-button></template>
        <span v-else>在用</span>
      </template></el-table-column>
    </el-table>
    <h3>资产履历</h3>
    <el-table :data="data.logs"><el-table-column prop="period" label="期间" width="100"/><el-table-column prop="asset_id" label="卡片 ID"/>
      <el-table-column label="事项"><template #default="{row}">{{row.action==='TRANSFER'?'调拨':labels[row.action]}}</template></el-table-column>
      <el-table-column prop="amount" label="金额" min-width="110"/><el-table-column prop="note" label="备注" min-width="170"/></el-table>
    <el-dialog v-if="dialog" :model-value="true" class="finance-dialog" append-to-body :title="`资产${dialog==='TRANSFER'?'调拨':labels[dialog]}`" width="min(550px,96vw)" @close="dialog=''">
      <el-form label-position="top">
        <div class="finance-grid">
          <template v-if="dialog==='BUY'">
            <el-form-item label="资产编号"><el-input v-model.trim="form.code"/></el-form-item>
            <el-form-item label="资产名称"><el-input v-model.trim="form.name"/></el-form-item>
            <el-form-item label="购置日"><el-date-picker v-model="form.date" value-format="YYYY-MM-DD" type="date"/></el-form-item>
            <el-form-item label="银行实付原值"><el-input-number v-model="form.amount" :controls="false" :min="0" :precision="2"/></el-form-item>
            <el-form-item label="预计残值"><el-input-number v-model="form.residual" :controls="false" :min="0" :precision="2"/></el-form-item>
            <el-form-item label="折旧月数"><el-input-number v-model="form.months" :min="1" :max="1200" :precision="0"/></el-form-item>
          </template>
          <el-form-item v-if="['BUY','TRANSFER'].includes(dialog)" label="使用部门"><el-input v-model.trim="form.department"/></el-form-item>
          <el-form-item v-if="['BUY','ASSIGN','TRANSFER'].includes(dialog)" label="领用人"><el-input v-model.trim="form.keeper"/></el-form-item>
          <el-form-item v-if="dialog==='DISPOSE'" label="处置收入（银行）"><el-input-number v-model="form.proceeds" :min="0" :precision="2" :controls="false"/></el-form-item>
        </div>
        <el-form-item v-if="dialog!=='BUY'" :label="dialog==='COUNT'?'盘点结果':'办理说明'"><el-input v-model.trim="form.note" maxlength="200"/></el-form-item>
      </el-form>
      <template #footer><el-button @click="dialog=''">取消</el-button><el-button type="primary" :loading="saving" @click="save">确认</el-button></template>
    </el-dialog>
  </AccountingPage>
</template>
