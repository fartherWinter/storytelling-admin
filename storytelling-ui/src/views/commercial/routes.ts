export default [
  { path:'/crm/leads', title:'线索与商机', permission:'erp:crm:list', component:()=>import('./Leads.vue') },
  { path:'/crm/quotations', title:'报价与价目表', permission:'erp:quote:list', component:()=>import('./Quotations.vue') },
  { path:'/trade/contracts', title:'销售合同', permission:'erp:contract:list', component:()=>import('./Contracts.vue') },
  { path:'/procurement/rfqs', title:'询价与定标', permission:'erp:rfq:list', component:()=>import('./Procurement.vue') },
  { path:'/procurement/performance', title:'供应商绩效', permission:'erp:rfq:list', component:()=>import('./Performance.vue') }
]
