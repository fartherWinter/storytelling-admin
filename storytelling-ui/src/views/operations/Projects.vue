<script setup lang="ts">
import {can} from '@/utils/permission'
import {useOperations,field,pick,cash,labels,type Row} from '@/api/operations'
import Desk from './Desk.vue'
import Grid from './Grid.vue'
const desk=useOperations('projects'),{rows,items,open}=desk
const edit=can('erp:projects:edit')
const tasks=(id:string)=>items('tasks').filter(t=>t.project_id===id)
function add(){
  open('新建项目','projects',[field('name','项目名称'),pick('leadId','项目负责人',items('employees')),field('deadline','交付日','date'),field('budget','成本预算（元）','money'),pick('saleId','关联销售单',items('sales'),true)])
}
function task(row:Row){
  const choices=['TASK','MILESTONE','RISK'].map(id=>({id,name:labels[id]}))
  open('新增事项','projects/tasks',[pick('kind','类型',choices),field('title','名称或风险说明'),pick('employeeId','责任人',items('employees')),pick('predecessor','前置事项',tasks(row.id).map(t=>({id:t.id,name:t.title})),true),field('starts','计划开始','date'),field('due','计划完成','date')],{projectId:row.id,kind:'TASK'},row.name)
}
function position(t:Row){
  const list=tasks(t.project_id),from=Math.min(...list.map(r=>Date.parse(r.starts))),to=Math.max(...list.map(r=>Date.parse(r.due)))+86400000
  return {left:((Date.parse(t.starts)-from)*100/(to-from))+'%',width:((Date.parse(t.due)+86400000-Date.parse(t.starts))*100/(to-from))+'%'}
}
</script>
<template>
  <Desk :desk="desk" title="项目交付" subtitle="收入取销售净履约额，成本汇总生产净领料、获批工时与费用。展开项目查看甘特图与交付条件。">
    <template v-if="edit" #actions><el-button type="primary" @click="add">新建项目</el-button></template>
    <Grid :rows="rows" :cols="{name:'项目',leader:'负责人',deadline:'截止日期',revenue:'收入',cost:'成本',margin:'利润',delivered:'交付日期'}" :width="168" empty="创建项目，分配任务或登记交付风险">
      <template #detail="{row}">
        <h3>{{row.order_no||'独立项目'}} · 成本余额 <span :class="{warn:row.available<0}">¥{{cash(row.available)}}</span></h3>
        <p>预算 ¥{{cash(row.budget)}}　材料 ¥{{cash(row.material)}}　人工 ¥{{cash(row.labor)}}　其他费用 ¥{{cash(row.expenses)}}</p>
        <p v-if="row.delivered">交付凭证：{{row.acceptance_note}}</p>
        <h3>计划与进度</h3>
        <div class="gantt" v-if="tasks(row.id).length">
          <div class="gantt-row" v-for="t in tasks(row.id)" :key="t.id">
            <span>{{t.title}}</span><span class="track"><i :class="{done:t.finished,risk:!t.finished&&t.kind==='RISK'}" :style="position(t)"/></span>
            <span class="muted">{{t.starts}} 至 {{t.due}}</span>
          </div>
        </div>
        <Grid compact :rows="tasks(row.id)" :cols="{kind:'类型',title:'事项',assignee:'负责人',depends:'依赖',due:'到期日',finished:'完成日期',result:'处理结果'}" :width="90" empty="尚未登记任务、里程碑或风险">
          <template v-if="edit" #actions="{row:t}"><el-button link v-if="!t.finished" type="primary" @click="open('办结事项','projects/tasks/finish',[field('note','处理结果')],{taskId:t.id},t.title)">办结</el-button></template>
        </Grid>
      </template>
      <template v-if="edit" #actions="{row}"><template v-if="!row.delivered">
        <el-button link type="primary" @click="task(row)">新增事项</el-button>
        <el-button link type="primary" @click="open('确认交付','projects/deliver',[field('note','验收说明或凭证编号')],{projectId:row.id},row.name+' · 交付后不可添加事项和费用。')">交付</el-button>
      </template></template>
    </Grid>
  </Desk>
</template>
<style scoped>
.gantt{padding:12px 0 20px}.gantt-row{display:grid;grid-template-columns:minmax(120px,1fr) 3fr 188px;gap:16px;align-items:center;padding:5px 0}.track{height:12px;background:#e5e9ef;border-radius:4px;position:relative}.track i{position:absolute;height:100%;background:var(--brand);border-radius:4px}.track i.done{background:#17765b}.track i.risk{background:#b45114}@media(max-width:820px){.gantt-row{grid-template-columns:1fr;gap:4px}}
</style>
