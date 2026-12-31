import axios from 'axios'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getToken, removeToken } from '@/utils/auth'
import { failureText } from './feedback'

// 创建axios实例
const service = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 10000, // 请求超时时间
})

let sessionPrompt
function reject(config, data, status, code) {
  const expired = status === 401 || ['401', '402', 'A00004'].includes(String(data?.code))
  const error = new Error(expired ? '登录已过期，请重新登录' : failureText(data?.msg || data?.message, status, code))
  error.name = expired ? 'SessionExpired' : 'RequestError'
  if (expired) {
    sessionPrompt ??= ElMessageBox.confirm(error.message, '登录提示', {
      confirmButtonText: '重新登录', cancelButtonText: '取消', type: 'warning'
    }).then(() => {
      removeToken()
      location.hash = '#/login'
    }).catch(() => {}).finally(() => { sessionPrompt = undefined })
  } else if (!config?.inlineError) {
    ElMessage({ message: error.message, type: 'error', duration: 5000 })
  }
  return Promise.reject(error)
}

// 请求拦截器
service.interceptors.request.use(
  config => {
      
    // 在发送请求之前做些什么
    const token = getToken()
    if (token) {
      // sa-token认证，将token添加到请求头
      config.headers['token'] = token
    }

    return config
  },
  error => {
    return reject(error.config, null, 0, error.code)
  }
)

// 响应拦截器
service.interceptors.response.use(
  response => {
    const res = response.data
    
    // 如果是二进制数据，直接返回
    if (response.config.responseType === 'blob') {
      return response
    }
    
    return String(res?.code) === '200' ? res : reject(response.config, res, response.status)
  },
  error => reject(error.config, error.response?.data, error.response?.status, error.code)
)

export default service
