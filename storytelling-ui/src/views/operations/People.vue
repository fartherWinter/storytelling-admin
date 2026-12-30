<script setup lang="ts">
import {can} from '@/utils/permission'
import {useOperations,field,pick,type Row} from '@/api/operations'
import Desk from './Desk.vue'
import Grid from './Grid.vue'
const desk=useOperations('people/employees'),{rows,items,open}=desk
const edit=can('erp:people:edit')
function employee(row?:Row){
  const common=[pick('departmentId','部门',items('departments')),field('title','岗位'),field('skills','技能','text',true),field('rate','小时费率（元）','money')]
  if(row)open('办理转岗','people/employees/transfer',common,{employeeId:row.id,departmentId:row.dept_id,title:row.title,skills:row.skills,rate:row.rate},row.name+' · 费率修改仅影响新申报的工时。')
  else open('登记入职','people/employees',[field('code','工号'),field('name','姓名'),...common,field('hired','入职日期','date'),pick('userId','关联系统账号',items('users'),true)])
}
</script>
<template>
  <Desk :desk="desk" title="员工与日历" subtitle="维护岗位、技能与工时费率。每人每日默认 8 小时，休息日可在日历中设为 0。" search="工号、姓名、部门或技能">
    <template #actions><el-button v-if="edit" type="primary" @click="employee()">登记入职</el-button></template>
    <Grid :rows="rows" :cols="{code:'工号',name:'姓名',department:'部门',title:'岗位',skills:'技能',rate:'小时费率',hired:'入职日期',ended:'离职日期',state:'状态'}" :width="154" empty="尚无员工档案">
      <template v-if="edit" #actions="{row}"><template v-if="row.state==='ACTIVE'">
        <el-button link type="primary" @click="employee(row)">转岗</el-button>
        <el-button link type="primary" @click="open('设置日历','people/employees/calendar',[field('date','日期','date'),field('hours','当日可排工时','money',false,8)],{employeeId:row.id},row.name)">日历</el-button>
        <el-button link type="danger" @click="open('办理离职','people/employees/leave',[field('note','离职原因')],{employeeId:row.id},row.name+' 将于今日离职，历史记录仍可查阅。')">离职</el-button>
      </template></template>
    </Grid>
    <section class="panel"><el-tabs><el-tab-pane label="工作日历"><Grid :rows="items('calendar')" :cols="{work_date:'日期',name:'员工',hours:'可排工时'}" empty="暂无例外排班，沿用默认工时"/></el-tab-pane>
      <el-tab-pane label="人事变动"><Grid :rows="items('history')" :cols="{created_at:'登记时间',name:'员工',action:'类型',department:'部门',title:'岗位',note:'说明'}"/></el-tab-pane></el-tabs></section>
  </Desk>
</template>
