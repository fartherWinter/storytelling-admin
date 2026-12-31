// 只在收到成功回执后释放编号；连接中断时由用户决定是否原样重试。
export function requestNumber(){
  let previous='',id=''
  return {
    for(path:string,body:unknown){
      const key=path+JSON.stringify(body)
      if(previous!==key){id=crypto.randomUUID();previous=key}
      return id
    },
    done(){previous=''}
  }
}

export function failureText(raw:unknown,status=0,code=''){
  if(code==='ECONNABORTED'||code==='ETIMEDOUT')return '请求超时，请核对结果后重试'
  if(code==='ERR_NETWORK')return '网络连接中断，请检查网络后重试'
  if(status===403)return '没有此操作权限，请联系管理员'
  const message=typeof raw==='string'?raw.replace(/\s*[（(]?(?:请求编号|追踪编号|trace[-_ ]?id|request[-_ ]?id)\s*[:：=].*$/i,'').trim():''
  if(message&&message.length<=200&&/[一-龥]/.test(message)&&
    !/exception|stacktrace|jdbc|sql|(?:select|insert|delete|update)\s+|\.java:|<html|[\r\n]/i.test(message))return message
  if(status>=500)return '服务暂不可用，请稍后重试'
  if(status===404)return '记录不存在，请刷新后核对'
  return '操作失败，请稍后重试'
}

export function readError(error:unknown,saved=false){
  if(error instanceof Error&&error.name==='SessionExpired')return ''
  if(saved)return '保存已成功，可重新加载'
  return error instanceof Error&&error.name==='RequestError'?error.message:'数据读取失败，请刷新重试'
}
