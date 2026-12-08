import axios from 'axios'
import { ElMessage } from 'element-plus'

/**
 * 统一的 Axios 实例。
 *
 * 约定（见 docs/02-架构.md §5）：
 *  - 后端返回 { code, message, data }
 *  - code === 0 表示成功，其他值一律当作业务失败
 *  - 失败时统一弹 ElMessage，调用方只需处理成功分支
 */
const request = axios.create({
  baseURL: '/api',
  timeout: 10000
})

request.interceptors.request.use((config) => {
  const token = localStorage.getItem('pms_token')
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

    if (body.code !== 0) {
      ElMessage.error(body.message || '请求失败')
      return Promise.reject(new Error(body.message || `业务错误 ${body.code}`))
    }

    return body.data
  },
  (error) => {
    const body = error.response?.data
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
