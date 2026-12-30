export default [
  {path:'/people/employees',title:'员工与日历',permission:'erp:people:view',component:()=>import('./People.vue')},
  {path:'/mfg/engineering',title:'物料与工艺',permission:'erp:mfg:view',component:()=>import('./Engineering.vue')},
  {path:'/mfg/plans',title:'生产计划',permission:'erp:mfg:plan',component:()=>import('./Plans.vue')},
  {path:'/mfg/jobs',title:'车间工单',permission:'erp:mfg:jobs',component:()=>import('./Jobs.vue')},
  {path:'/qms/inspections',title:'检验与追溯',permission:'erp:qms:view',component:()=>import('./Quality.vue')},
  {path:'/maintenance/devices',title:'设备与维保',permission:'erp:maintenance:view',component:()=>import('./Devices.vue')},
  {path:'/projects/portfolio',title:'项目交付',permission:'erp:projects:view',component:()=>import('./Projects.vue')},
  {path:'/projects/charges',title:'工时与费用',permission:'erp:charges:view',component:()=>import('./Charges.vue')}
]
