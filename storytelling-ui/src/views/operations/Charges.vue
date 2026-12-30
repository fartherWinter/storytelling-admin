<script setup lang="ts">
import {ref,computed} from 'vue'
import {can} from '@/utils/permission'
import {useOperations,field,pick,cash,type Row} from '@/api/operations'
import Desk from './Desk.vue'
import Grid from './Grid.vue'
const desk=useOperations('projects/charges'),{rows,items,open}=desk
const edit=can('erp:charges:submit'),review=can('erp:charges:review'),pay=can('erp:charges:settle')
const state=ref(''),records=computed(()=>rows.value.filter(r=>!state.value||r.state===state.value))
const loans=computed(()=>items('advances').filter(r=>(!state.value||r.state===state.value)&&Object.values(r).some(v=>String(v??'').toLowerCase().includes(desk.state.search.toLowerCase()))))
function add(time:boolean,loan?:Row){
  const fields=[pick('projectId','项目',items('projects'),true)]
  if(!loan)fields.unshift(pick('employeeId','员工',items('employees')))
  if(time)fields.push(pick('jobId','在制工单',items('jobs'),true),field('started','开始时刻','time'),field('ended','结束时刻','time'))
  else fields.push(field('amount','实际报销额（元）','money'),pick('budgetId','占用预算',items('budgets'),true))
  fields.push(field('note',time?'工作内容':'报销事由与凭据'))
  const linked=loan?{employeeId:loan.employee_id,advanceId:loan.id}:{}
  open(time?'提交工时':'申请报销','projects/charges',fields,{kind:time?'TIME':'EXPENSE',...linked},time?'请至少选择项目或工单。关联工单会自动带入所属项目。':loan?`${loan.employee} · 已借 ¥${cash(loan.amount)}，核销时多退少补。全额退回请填 0，留空预算。`:'抵扣已付借款请从下方借款记录选择「关联报销」。')
}
function decision(row:Row,approve:boolean,loan=false){
  open(approve?'审核通过':'驳回申请',(loan?'projects/advances/':'projects/charges/')+(approve?'approve':'reject'),[field('comment','审批意见')],loan?{advanceId:row.id}:{chargeId:row.id},`${row.employee} · ${row.note} · ¥${cash(row.amount)}`)
}
function settle(row:Row){
  const delta=Number(row.balance)
  open('确认核销','projects/charges/settle',[field('difference',delta<0?'员工退回（元）':'补付差额（元）','money',false,Math.abs(delta)),field('voucher','收付凭证编号')],{chargeId:row.id},`已预借 ¥${cash(row.advance)}，实际费用 ¥${cash(row.amount)}。`)
}
</script>
<template>
  <Desk :desk="desk" title="工时与费用" subtitle="工时按员工费率核算，提交后由其他人员审批。费用核销按实际报销额计入项目，借款差额多退少补。" search="姓名、项目、事由或工单号">
    <template v-if="edit" #actions><el-button @click="open('申请借款','projects/advances',[pick('employeeId','员工',items('employees')),field('amount','借款金额（元）','money'),field('note','事由')])">申请借款</el-button><el-button @click="add(false)">申请报销</el-button><el-button type="primary" @click="add(true)">提交工时</el-button></template>
    <template #filters><el-select v-model="state" style="width:150px"><el-option value="" label="全部状态"/><el-option value="PENDING" label="待审批"/><el-option value="APPROVED" label="已通过"/><el-option value="REJECTED" label="已驳回"/><el-option value="PAID" label="已出借"/><el-option value="LINKED" label="报销中"/><el-option value="SETTLED" label="已核销"/></el-select></template>
    <Grid :rows="records" :cols="{kind:'类型',employee:'员工',project:'项目',job_id:'工单',minutes:'时长（分钟）',amount:'费用',advance:'已预借',note:'事由',state:'状态'}" :width="128" empty="暂无工时或费用申请">
      <template #detail="{row}"><h3>{{row.owner}} · {{row.note}}</h3>
        <p v-if="row.kind==='TIME'">{{row.started}} 至 {{row.ended}} · {{row.minutes}} 分钟</p>
        <p v-else>{{row.balance<0?'员工退回':'补付差额'}} ¥{{cash(Math.abs(row.balance))}} · 核销凭证：{{row.voucher||'未登记'}}</p><p>审核意见：{{row.comment||'待审核'}}</p>
      </template>
      <template v-if="review||pay" #actions="{row}"><template v-if="review&&row.state==='PENDING'&&!row.mine">
        <el-button link type="primary" @click="decision(row,true)">通过</el-button><el-button link type="danger" @click="decision(row,false)">驳回</el-button>
      </template><el-button link type="primary" v-if="pay&&row.kind==='EXPENSE'&&row.state==='APPROVED'" @click="settle(row)">核销</el-button></template>
    </Grid>
    <section class="panel"><h3>员工借款 · {{loans.length}} 笔</h3>
      <Grid :rows="loans" :cols="{employee:'员工',owner:'申请人',amount:'借款金额',note:'事由',comment:'审批意见',payment_voucher:'付款凭证',state:'状态'}" :width="128" empty="暂无借款记录">
        <template v-if="edit||review||pay" #actions="{row}">
          <template v-if="review&&row.state==='PENDING'&&!row.mine">
            <el-button link type="primary" @click="decision(row,true,true)">通过</el-button>
            <el-button link type="danger" @click="decision(row,false,true)">驳回</el-button>
          </template>
          <el-button v-if="pay&&row.state==='APPROVED'" link type="primary" @click="open('登记出借','projects/advances/pay',[field('voucher','付款凭证')],{advanceId:row.id},`${row.employee} · ${row.note} · ¥${cash(row.amount)}`)">登记出借</el-button>
          <el-button v-if="edit&&row.mine&&row.state==='PAID'" link type="primary" @click="add(false,row)">关联报销</el-button>
        </template>
      </Grid>
    </section>
  </Desk>
</template>
