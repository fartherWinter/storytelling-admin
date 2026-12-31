export function validPage(current:number,total:number,size:number){
  return Math.min(current,Math.max(1,Math.ceil(total/size)))
}
