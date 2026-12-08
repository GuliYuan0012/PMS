import axios from 'axios'
import { ElMessage } from 'element-plus'

export const TOKEN_KEY = 'pms_token'
export const USER_KEY = 'pms_user'

/** 认证失效（未登录/令牌过期）时统一清态并回登录页。 */
function handleUnauthorized() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
  if (!window.location.pathname.startsWith('/login')) {
    const redirect = encodeURIComponent(window.location.pathname + window.location.search)
    window.location.href = `/login?redirect=${redirect}`
  }
}

const request = axios.create({
  baseURL: '/api',
  timeout: 10000
})

request.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

request.interceptors.response.use(
  (response) => {
    const body = response.data
    if (!body || typeof body.code === 'undefined') {
      ElMessage.error('响应格式不正确')
      return Promise.reject(new Error('INVALID_RESPONSE'))
    }
    if (body.code === 1002) {
      ElMessage.error('登录已失效，请重新登录')
      handleUnauthorized()
      return Promise.reject(new Error('UNAUTHORIZED'))
    }
    if (body.code !== 0) {
      ElMessage.error(body.message || '请求失败')
      return Promise.reject(new Error(body.message || `业务错误 ${body.code}`))
    }
    return body.data
  },
  (error) => {
    const status = error.response?.status
    const body = error.response?.data
    if (status === 401 || body?.code === 1002) {
      ElMessage.error('登录已失效，请重新登录')
      handleUnauthorized()
      return Promise.reject(error)
    }
    if (status === 403 || body?.code === 1003) {
      ElMessage.error(body?.message || '无权访问该资源')
      return Promise.reject(error)
    }
    if (body?.message) {
      ElMessage.error(body.message)
    } else if (error.code === 'ECONNABORTED') {
      ElMessage.error('请求超时，请稍后重试')
    } else {
      ElMessage.error('网络异常，请检查后端服务是否启动')
    }
    return Promise.reject(error)
  }
)

export default request
