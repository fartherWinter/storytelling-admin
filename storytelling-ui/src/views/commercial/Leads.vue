<script setup lang="ts">
import {computed,onActivated,onDeactivated,reactive,ref} from 'vue'
import {useRouter} from 'vue-router'
import {can} from '@/utils/permission'
import {money,time} from '@/api/trade'
import {crm,get,post,useAction,type Lead,type LeadDetail,type Slice} from '@/api/commercial'
import './commercial.css'

type Leads=Slice<Lead> & {funnel:{stage:string;count:number;amount:number}[]}
const stages:Record<string,string>={LEAD:'新线索',OPPORTUNITY:'商机',QUOTED:'已报价',WON:'已签约',LOST:'已关闭'}
const endpoint=crm+'/leads',router=useRouter(),{saving,run}=useAction()
const keyword=ref(''),scope=ref(''),stage=ref(''),page=ref(1),loading=ref(false)
const list=ref<Leads>(),row=ref<Lead>(),detail=ref<LeadDetail>(),creating=ref(false),action=ref('')
const lead=reactive({id:'',company:'',contact:'',phone:'',source:'客户咨询',expected:0,followOn:'',pool:false})
const note=ref(''),followOn=ref(''),owner=ref<number>(),customer=ref<number>()
const contact=reactive({name:'',phone:'',job:''})
const canEdit=computed(()=>can('erp:crm:edit'))
const mine=computed(()=>row.value?.ownerId===list.value?.me||can('*:*:*'))
const open=computed(()=>row.value&&!['WON','LOST'].includes(row.value.stage))
const metrics=computed(()=>Object.entries(stages).map(([key,title])=>{
  const group=list.value?.funnel.find(i=>i.stage===key)
  return {key,title,count:group?.count||0,amount:group?.amount||0}
}))
let seq=0
async function load(current=1){
  const token=++seq
  loading.value=true
  try{
    const data=await get<Leads>(endpoint,{keyword:keyword.value,scope:scope.value,stage:stage.value,current})
    if(seq===token){list.value=data;page.value=current}
  }catch{if(seq===token)list.value=undefined}
  finally{if(seq===token)loading.value=false}
}
function start(){
  Object.assign(lead,{id:crypto.randomUUID(),company:'',contact:'',phone:'',source:'客户咨询',
    expected:0,followOn:list.value?.today||'',pool:false})
  creating.value=true
}
function save(){
  run(async()=>{
    await post(endpoint,{...lead,followOn:lead.followOn||null})
    creating.value=false
    scope.value=lead.pool?'POOL':'MINE';stage.value='';keyword.value=lead.phone.replace(/[()（）\s-]/g,'')
    await load()
  },'已录入线索')
}
async function inspect(item:Lead){
  const info=await get<LeadDetail>(endpoint+'/'+item.id)
  detail.value=info
  row.value=item
  action.value='follow';note.value='';followOn.value=item.followOn||'';owner.value=undefined
  customer.value=info.matches?.[0]?.id
  Object.assign(contact,{name:'',phone:'',job:''})
}
function apply(key:string){
  const item=row.value
  if(!item)return
  run(async()=>{
    const body=key==='contacts'?contact:{note:note.value,followOn:followOn.value||null,ownerId:owner.value,customerId:customer.value}
    await post(`${endpoint}/${item.id}/${key}`,body)
    row.value=undefined
    await load(page.value)
    const next=list.value?.records.find(i=>i.id===item.id)
    if(next&&['follow','convert','contacts'].includes(key))await inspect(next)
  },'已更新线索')
}
onActivated(()=>load(page.value))
onDeactivated(()=>{seq++;creating.value=false;row.value=undefined})
</script>

<template>
  <section class="page commercial" data-testid="commercial-leads">
    <header class="page-header"><h2>线索与商机</h2>
      <el-button v-if="canEdit" type="primary" @click="start">新建线索</el-button>
    </header>
    <nav class="funnel" aria-label="销售漏斗">
      <button v-for="m in metrics" :key="m.key" :aria-pressed="stage===m.key"
              @click="stage=stage===m.key?'':m.key;load()">
        <span>{{m.title}}</span><strong>{{m.count}}</strong><small>{{money(m.amount)}}</small>
      </button>
    </nav>
    <form class="toolbar" @submit.prevent="load()">
      <el-input v-model="keyword" clearable placeholder="搜索客户、联系人或电话" @clear="load()"/>
      <el-select v-model="scope" aria-label="归属" @change="load()">
        <el-option label="全部线索" value=""/><el-option label="我负责的" value="MINE"/>
        <el-option label="客户公海" value="POOL"/><el-option label="跟进逾期" value="LATE"/>
      </el-select>
      <el-button native-type="submit">查询</el-button>
      <el-button v-if="stage" link type="primary" @click="stage='';load()">清除阶段筛选</el-button>
    </form>
    <el-table :data="list?.records||[]" v-loading="loading" empty-text="没有匹配的线索">
      <el-table-column label="客户 / 来源" min-width="185"><template #default="{row:item}">
        <el-button type="primary" link @click="run(()=>inspect(item))">{{item.company}}</el-button>
        <span class="commercial-secondary">{{item.source}}</span>
      </template></el-table-column>
      <el-table-column label="联系人" min-width="135"><template #default="{row:item}">
        {{item.contact}}<span class="commercial-secondary">{{item.phone}}</span>
      </template></el-table-column>
      <el-table-column label="阶段" min-width="100"><template #default="{row:item}">{{stages[item.stage]}}</template></el-table-column>
      <el-table-column label="负责人" min-width="100"><template #default="{row:item}">{{item.owner||'公海'}}</template></el-table-column>
      <el-table-column label="预计金额" min-width="120" align="right"><template #default="{row:item}">{{money(item.expected)}}</template></el-table-column>
      <el-table-column label="下次跟进" min-width="140"><template #default="{row:item}">
        <span :class="{'commercial-late':item.overdue}">{{item.followOn||'—'}} {{item.overdue?'已逾期':''}}</span>
      </template></el-table-column>
      <el-table-column width="82" fixed="right" label="操作"><template #default="{row:item}">
        <el-button link type="primary" @click="run(()=>inspect(item))">{{canEdit&&!item.ownerId?'领取':'查看'}}</el-button>
      </template></el-table-column>
    </el-table>
    <el-pagination hide-on-single-page layout="prev,pager,next" :current-page="page" :page-size="20" :total="list?.total||0" @current-change="load"/>
    <el-dialog v-model="creating" title="新建线索" class="commercial-sheet" width="550px">
      <el-form label-position="top" @submit.prevent="save">
        <el-form-item label="客户名称" required><el-input v-model="lead.company" maxlength="200"/></el-form-item>
        <div class="commercial-fields">
          <el-form-item label="联系人" required><el-input v-model="lead.contact" maxlength="100"/></el-form-item>
          <el-form-item label="联系电话" required><el-input v-model="lead.phone" maxlength="30"/></el-form-item>
          <el-form-item label="线索来源" required><el-input v-model="lead.source" maxlength="60"/></el-form-item>
          <el-form-item label="预计金额（元）"><el-input-number v-model="lead.expected" :precision="2" :min="0" :controls="false"/></el-form-item>
        </div>
        <el-form-item label="下次跟进"><el-date-picker v-model="lead.followOn" value-format="YYYY-MM-DD" placeholder="选择日期"/></el-form-item>
        <el-checkbox v-model="lead.pool">放入公海，等待领取</el-checkbox>
      </el-form>
      <template #footer><el-button @click="creating=false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存线索</el-button></template>
    </el-dialog>
    <el-drawer :model-value="!!row" :title="row?.company" size="560px" class="commercial-sheet" @close="row=undefined">
      <template v-if="row&&detail">
        <div class="commercial-summary">
          <div>阶段<b>{{stages[row.stage]}}</b></div><div>预计金额<b>{{money(row.expected)}}</b></div>
          <div>负责人<b>{{row.owner||'公海'}}</b></div>
        </div>
        <p>{{row.contact}} · {{row.phone}}</p>
        <div class="commercial-cells">
          <el-button v-if="row.customerId&&can('erp:customer:list')" @click="router.push({path:'/erp/customer',query:{follow:row.customerId}})">客户档案</el-button>
          <el-button v-if="row.stage==='OPPORTUNITY'&&mine&&can('erp:quote:edit')" type="primary"
                     @click="router.push({path:'/crm/quotations',query:{leadId:row.id}})">创建报价</el-button>
          <el-button v-if="!row.ownerId&&canEdit&&open" type="primary" :loading="saving" @click="apply('claim')">领取到我的线索</el-button>
        </div>
        <template v-if="canEdit&&mine&&row.ownerId&&open">
          <h3>更新进展</h3>
          <el-form label-position="top">
            <el-form-item>
              <el-select v-model="action" aria-label="操作">
                <el-option value="follow" label="记录跟进"/><el-option v-if="!row.customerId" value="convert" label="转为客户与商机"/>
                <el-option v-if="row.customerId" value="contacts" label="添加联系人"/>
                <el-option value="transfer" label="转移负责人"/><el-option value="release" label="退回公海"/>
                <el-option value="lose" label="关闭商机"/>
              </el-select>
            </el-form-item>
            <el-form-item v-if="action==='transfer'" label="新负责人">
              <el-select v-model="owner" filterable><el-option v-for="o in detail.owners" :key="o.id" :value="o.id" :label="o.name" :disabled="o.id===row.ownerId"/></el-select>
            </el-form-item>
            <template v-if="action==='contacts'">
              <el-form-item label="姓名"><el-input v-model="contact.name"/></el-form-item>
              <el-form-item label="电话"><el-input v-model="contact.phone"/></el-form-item>
              <el-form-item label="职务"><el-input v-model="contact.job"/></el-form-item>
            </template>
            <template v-else-if="action==='convert'">
              <el-form-item v-if="detail.matches.length" label="已有匹配客户，选择关联档案">
                <el-select v-model="customer"><el-option v-for="c in detail.matches" :key="c.id" :value="c.id" :label="c.name+' · '+c.code"/></el-select>
              </el-form-item>
              <p v-else class="muted">将根据当前线索建立客户档案与主要联系人。</p>
            </template>
            <template v-else>
              <el-form-item :label="action==='follow'?'跟进内容':'原因'"><el-input v-model="note" type="textarea" :maxlength="action==='follow'?500:300"/></el-form-item>
              <el-form-item v-if="action==='follow'" label="下次跟进"><el-date-picker v-model="followOn" value-format="YYYY-MM-DD"/></el-form-item>
            </template>
            <el-button type="primary" :loading="saving" @click="apply(action)">确认更新</el-button>
          </el-form>
        </template>
        <template v-if="detail.contacts.length">
          <h3>客户联系人</h3>
          <p v-for="p in detail.contacts" :key="p.phone">{{p.name}} · {{p.phone}} <span class="muted">{{p.job}}</span></p>
        </template>
        <h3>跟进历史</h3>
        <article v-for="(item,index) in detail.history" :key="index" class="commercial-block">
          <span class="commercial-secondary">{{time(item.createdAt)}} · {{item.actor}}</span>
          <p>{{item.note}}</p><span v-if="item.followOn" class="commercial-secondary">下次跟进 {{item.followOn}}</span>
        </article>
      </template>
    </el-drawer>
  </section>
</template>

<style scoped>
.funnel{display:flex;gap:10px;overflow:auto;margin-bottom:22px}
.funnel button{flex:1 0 108px;display:grid;gap:5px;text-align:left;color:var(--slate);padding:13px 16px;border:1px solid var(--line);background:white;border-radius:9px;cursor:pointer}
.funnel strong{font-size:24px;color:var(--ink)}
.funnel button[aria-pressed=true],.funnel button:hover{border-color:var(--brand);color:var(--brand);background:var(--tint)}
</style>
