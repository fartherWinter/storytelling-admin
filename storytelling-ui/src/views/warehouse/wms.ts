import {get,post} from '@/api/chronos'
import {ElMessage} from 'element-plus'
export type Places={warehouses:{id:number;name:string;code:string}[];zones:{id:number;name:string;warehouseId:number}[];locations:{id:number;code:string;zone:string;warehouseId:number}[]}
export const loadPlaces=()=>get<Places>('/erp/wms/locations')
export const empty:Places={warehouses:[],zones:[],locations:[]}
export async function save(path:string,data:object){
  const result=await post('/erp/wms/'+path,data)
  ElMessage.success('操作已保存')
  return result
}
