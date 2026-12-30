export default [
  {path:'/wms/locations',title:'库区与库位',permission:'erp:wms:list',component:()=>import('./Locations.vue')},
  {path:'/wms/lots',title:'批次与追溯',permission:'erp:wms:list',component:()=>import('./Lots.vue')},
  {path:'/wms/picking',title:'预留与拣货',permission:'erp:wms:pick',component:()=>import('./Picking.vue')},
  {path:'/wms/shipments',title:'发运与签收',permission:'erp:wms:pick',component:()=>import('./Picking.vue')},
]
