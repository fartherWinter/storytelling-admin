<template>
  <div class="shell" @keydown.esc="open = false">
    <header class="mobile-bar">
      <button aria-label="展开菜单" @click="open = true"><el-icon><Expand/></el-icon> Chronos</button>
      <span>{{ name }} · {{ role }}</span>
    </header>
    <div v-if="open" class="scrim" @click="open = false"/>
    <aside :class="{open}">
      <router-link to="/dashboard/index" class="brand"><img src="/chronos.svg" alt="" width="28" height="28">Chronos</router-link>
      <input v-if="tree.length" class="menu-filter" v-model.trim="filter" type="search" aria-label="筛选菜单" placeholder="查找功能"/>
      <nav aria-label="业务导航" @click="open = false">
        <router-link to="/dashboard/index">工作台</router-link>
        <div v-for="group in menus" :key="group.title" class="nav-group">
          <h3>{{ group.title }}</h3>
          <router-link v-for="item in group.items" :key="item.path" :to="item.path">{{ item.title }}</router-link>
        </div>
        <button v-if="error" @click.stop="load">重新加载菜单</button>
      </nav>
      <el-dropdown trigger="click" placement="top-start" @command="logout">
        <button class="profile"><span class="portrait">{{ name.slice(0,1).toUpperCase() }}</span>
          <span><b class="user-name">{{ name }}</b><small>{{ role }}</small></span><el-icon><ArrowDown/></el-icon>
        </button>
        <template #dropdown><el-dropdown-menu><el-dropdown-item command="out">退出登录</el-dropdown-item></el-dropdown-menu></template>
      </el-dropdown>
    </aside>
    <div class="content"><AppMain/></div>
  </div>
</template>
<script setup>
import {computed,ref,watch,onMounted,nextTick} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {ElMessageBox} from 'element-plus'
import {can,setPermissions} from '@/utils/permission'
import {removeToken} from '@/utils/auth'
import request from '@/utils/request'
import AppMain from './components/AppMain.vue'
import {access,businessPages} from '@/router'
const route=useRoute(),router=useRouter()
const open=ref(false), error=ref(false), tree=ref([]), identity=ref({})
const names={admin:'系统管理员',keeper:'库管员',operator:'业务员',approver:'审批员',reader:'报表查看员',finance:'财务人员',manager:'经营管理者',mallops:'商城运营',sales_rep:'销售专员',purchaser:'采购员',cashier:'出纳',accountant:'会计',finance_lead:'财务主管',personnel:'人事专员',planner:'生产计划员',foreman:'车间班长',inspector:'质检员',technician:'设备工程师',projectlead:'项目经理'}
const name=computed(()=>route.meta.displayName || identity.value.user?.nickName || '我的账户')
const role=computed(()=> (route.meta.roles || identity.value.roles || []).map(k=>names[k]).filter(Boolean).join(' · ') || '企业成员')
const sections=[['仓储作业','/erp/inventory','/erp/planning','/erp/chronos'],['进销存与往来','/trade/purchases','/trade/sales','/trade/settlements'],['商城','/mall/operations'],['基础资料','/erp/customer','/erp/product','/erp/supplier'],['审批与协作','/workflow/transfers','/workflow/admin','/conference/create'],['数据与系统','/report/center','/system/users','/system/roles']]
const domains={crm:'客户经营',procurement:'采购协同',wms:'仓储中心',accounting:'财务管理',people:'组织人事',mfg:'生产制造',qms:'质量管理',maintenance:'设备管理',projects:'项目管理',insights:'经营决策',desk:'个人中心',trade:'进销存与往来'}
for (const {path} of businessPages) {
  const title=domains[path.split('/')[1]] || '业务应用'
  const group=sections.find(s=>s[0]===title)
  if(group)group.push(path)
  else if(title==='个人中心')sections.unshift([title,path])
  else sections.push([title,path])
}
const filter=ref('')
const menus=computed(()=>{
  const entries=new Map()
  function collect(nodes,base=''){
    for(const node of nodes||[]){
      if(node.hidden) continue
      const path=node.path.startsWith('/')?node.path:`${base}/${node.path}`
      if(node.children?.length) collect(node.children,path)
      else if(access[path]?.some(can)) entries.set(path,{path,title:node.meta?.title || router.resolve(path).meta.title})
    }
  }
  collect(tree.value)
  return sections.map(([title,...paths])=>({title,items:paths.map(p=>entries.get(p)).filter(i=>i && (!filter.value || title.includes(filter.value)||i.title.includes(filter.value)))})).filter(s=>s.items.length)
})
async function load(){
  try{
    if(!route.meta.displayName){identity.value=(await request.post('/sys/login/getInfo')).data;setPermissions(identity.value.permission)}
    tree.value=(await request.post('/sys/login/getRouters')).data
    error.value=false
  }catch{error.value=true}
}
async function logout(){
  if(!await ElMessageBox.confirm('确认退出当前账户？','退出登录',{confirmButtonText:'退出',cancelButtonText:'取消'}).catch(()=>false)) return
  try { await request.post('/sys/login/logout') } finally {setPermissions([]);removeToken();router.replace('/login')}
}
const origins=[]
watch(()=>route.fullPath,async (to,from)=>{
  open.value=false;filter.value=''
  const scope=String(route.meta.userId)+route.meta.grants
  const last=origins.at(-1)
  if(last?.scope!==scope||last.target!==from)origins.length=0
  if(origins.at(-1)?.path!==to){
    if(route.query.from)origins.push({path:from,target:to,scope,y:window.scrollY,focus:document.activeElement})
    else origins.length=0
    window.scrollTo(0,0)
    return
  }
  const saved=origins.pop()
  await nextTick()
  requestAnimationFrame(()=>{
    if(saved.focus?.isConnected)saved.focus.focus({preventScroll:true})
    window.scrollTo(0,saved.y)
  })
})
watch(()=>route.meta.grants,(next,prev)=>{if(prev && next!==prev)load()})
onMounted(load)
</script>
<style scoped>
.shell{--side:clamp(184px,13.7vw,222px);min-height:100dvh}
aside{position:fixed;inset:0 auto 0 0;width:var(--side);background:#f6f8fb;display:flex;flex-direction:column;border-right:1px solid var(--line);z-index:1100}
.content{margin-left:var(--side);min-width:0}
.menu-filter{margin:0 14px 10px;border:1px solid var(--line);border-radius:7px;padding:9px 12px;min-width:0;background:white;color:var(--ink)}
.brand{display:flex;align-items:center;gap:10px;padding:20px 22px 29px;font:700 22px 'Segoe UI',sans-serif;letter-spacing:-.6px;color:var(--ink);text-decoration:none}
nav{padding:4px 12px 22px;flex:1;overflow:auto;scrollbar-width:thin}
nav a{display:flex;align-items:center;padding:10px 17px;min-height:38px;color:var(--ink);border-radius:7px;font-weight:500;text-decoration:none;margin-bottom:3px}
nav a:hover,.profile:hover{background:#eaf0f7}nav a.router-link-active{color:var(--brand);background:#e6ebfc;font-weight:650}
.nav-group{margin-top:18px;padding-top:14px;border-top:1px solid var(--line)}
.nav-group:first-of-type{border:0;padding-top:4px;margin-top:25px}
h3{color:#737f96;font-size:12px;margin:0 16px 9px;font-weight:500}
button{border:0;background:none;color:inherit;cursor:pointer}
.profile{display:flex;gap:10px;align-items:center;text-align:left;padding:18px 16px;width:100%;color:var(--ink)}
.profile>span:nth-child(2){min-width:0;flex:1}.user-name,small{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}small{margin-top:5px;color:var(--slate)}
.portrait{display:grid;place-items:center;background:#dce4ff;color:var(--brand);border-radius:50%;width:34px;height:34px;font-weight:600}
.mobile-bar,.scrim{display:none}
@media(max-width:760px){.content{margin:0}aside{display:none;width:235px}aside.open{display:flex}.scrim{display:block;position:fixed;inset:0;background:#14203566;z-index:1099}.mobile-bar,.mobile-bar button{display:flex;align-items:center;gap:10px}.mobile-bar{border-bottom:1px solid var(--line);height:58px;padding:0 16px;justify-content:space-between;font-size:13px;color:var(--slate)}.mobile-bar button{font-weight:700;font-size:17px;color:var(--ink);padding:0}.mobile-bar span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}}
</style>
