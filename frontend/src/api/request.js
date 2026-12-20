import axios from 'axios'
import { ElMessage } from 'element-plus'
import { resolveErrorMessage, OPERATION_TOO_FAST_MESSAGE } from '@/config/errorCodes'
import { currentAudience, requestIdOf } from '@/utils/error'
import { beginRequest, endRequest } from '@/composables/useRequestLoading'
import { mobileReadonly } from '@/utils/pageMode'

export const TOKEN_KEY = 'pms_token'
export const USER_KEY = 'pms_user'

const MUTATION_METHODS = new Set(['post', 'put', 'patch', 'delete'])
/** 正在进行中的写请求（方法+URL+参数+体），用于全局防重复提交 */
const pendingMutations = new Map()

function notifyError(message) {
  ElMessage({ type: 'error', message, grouping: true, duration: 3000, showClose: true })
}

function notifyInfo(message) {
  ElMessage({ type: 'info', message, grouping: true, duration: 2000 })
}

/** 认证失效（未登录/令牌过期）时统一清态并回登录页。 */
function handleUnauthorized() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
  if (!window.location.pathname.startsWith('/login')) {
    const redirect = encodeURIComponent(window.location.pathname + window.location.search)
    window.location.href = `/login?redirect=${redirect}`
  }
}

function isLoginConfig(config) {
  return String(config?.url || '').includes('/auth/login')
}

function mutationKey(config) {
  const method = String(config.method || 'get').toLowerCase()
  if (!MUTATION_METHODS.has(method)) return null
  // FormData（文件上传）不做去重键，避免不同文件被误判为重复请求
  if (typeof FormData !== 'undefined' && config.data instanceof FormData) return null
  let data = config.data
  if (data !== undefined && data !== null && typeof data !== 'string') {
    try { data = JSON.stringify(data) } catch { data = String(data) }
  }
  let params = config.params
  if (params !== undefined && params !== null && typeof params !== 'string') {
    try { params = JSON.stringify(params) } catch { params = String(params) }
  }
  return `${method} ${config.url || ''} ${params || ''} ${data || ''}`
}

function attachBizError(error, code, backendMessage, friendlyMessage, requestId = '') {
  error.bizCode = code
  error.bizMessage = backendMessage || friendlyMessage || ''
  error.friendlyMessage = friendlyMessage || backendMessage || ''
  error.requestId = requestId || ''
  return error
}

function releaseMutation(config) {
  if (config?.__mutationKey) pendingMutations.delete(config.__mutationKey)
}

function finishLoading(config) {
  if (config?.__loading) {
    config.__loading = false
    endRequest()
  }
}

const request = axios.create({
  baseURL: '/api',
  timeout: 10000
})

request.interceptors.request.use((config) => {
  // 管理页手机端只读模式：拦截所有写请求（读请求照常）
  const method = String(config.method || 'get').toLowerCase()
  if (MUTATION_METHODS.has(method) && mobileReadonly.value) {
    const err = new Error('MOBILE_READONLY')
    err.isMobileReadonlyBlocked = true
    err.config = config
    return Promise.reject(err)
  }

  // 管理端全局小区切换：功能未显式传 projectId 的管理端 GET 自动补当前小区
  if (
    String(config.method || 'get').toLowerCase() === 'get' &&
    String(config.url || '').startsWith('/admin/') &&
    !config.skipProjectScope
  ) {
    const selectedProject = localStorage.getItem('pms_admin_project_id')
    if (selectedProject) {
      config.params = { ...(config.params || {}) }
      if (
        config.params.projectId === undefined ||
        config.params.projectId === null ||
        config.params.projectId === ''
      ) {
        const pid = Number(selectedProject)
        if (Number.isFinite(pid)) config.params.projectId = pid
      }
    }
  }

  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }

  const key = mutationKey(config)
  if (key) {
    if (pendingMutations.has(key)) {
      const err = new Error('请勿重复提交')
      err.isDuplicateSubmit = true
      err.config = config
      return Promise.reject(err)
    }
    pendingMutations.set(key, true)
    config.__mutationKey = key
  }

  config.__loading = true
  beginRequest()
  return config
})

request.interceptors.response.use(
  (response) => {
    finishLoading(response.config)
    releaseMutation(response.config)

    const body = response.data
    const config = response.config || {}
    const audience = currentAudience()
    const requestId = requestIdOf(response)
    if (!body || typeof body.code === 'undefined') {
      const message = resolveErrorMessage({ technical: true, audience, requestId })
      notifyError(message)
      return Promise.reject(attachBizError(new Error('INVALID_RESPONSE'), undefined, '', message, requestId))
    }

    const login = isLoginConfig(config)
    if (body.code === 1002) {
      const message = resolveErrorMessage({ code: 1002, message: body.message, login, audience, requestId })
      notifyError(message)
      const err = attachBizError(new Error(message), 1002, body.message, message, requestId)
      if (!login) handleUnauthorized()
      return Promise.reject(err)
    }

    if (body.code !== 0) {
      const message = resolveErrorMessage({ code: body.code, message: body.message, login, audience, requestId })
      notifyError(message)
      return Promise.reject(attachBizError(new Error(message), body.code, body.message, message, requestId))
    }

    return body.data
  },
  (error) => {
    if (error.isMobileReadonlyBlocked) {
      ElMessage({
        type: 'info',
        message: '当前页面在手机端仅支持查看，建议使用 PC 操作',
        grouping: true,
        duration: 2400,
        showClose: true
      })
      return Promise.reject(error)
    }
    if (error.isDuplicateSubmit) {
      notifyInfo(OPERATION_TOO_FAST_MESSAGE)
      return Promise.reject(error)
    }

    const config = error.config || {}
    finishLoading(config)
    releaseMutation(config)

    const status = error.response?.status
    const body = error.response?.data
    const code = body?.code
    const login = isLoginConfig(config)
    const timeout = error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT'
    const network = !error.response
    const audience = currentAudience()
    const requestId = requestIdOf(error)

    if (login) {
      // 登录接口：不触发“登录失效”跳转，展示具体原因（密码错误/账号锁定/禁用）
      const message = resolveErrorMessage({ code: code ?? status, status, message: body?.message, login: true, timeout, network, audience, requestId })
      notifyError(message)
      return Promise.reject(attachBizError(error, code ?? status, body?.message, message, requestId))
    }

    if (status === 401 || code === 1002) {
      const message = resolveErrorMessage({ code: 1002, status: 401, message: body?.message, audience, requestId })
      notifyError(message)
      handleUnauthorized()
      return Promise.reject(attachBizError(error, code ?? 1002, body?.message, message, requestId))
    }

    const message = resolveErrorMessage({ code, status, message: body?.message, timeout, network, audience, requestId })
    if (!config.silentError) notifyError(message)
    return Promise.reject(attachBizError(error, code ?? status, body?.message, message, requestId))
  }
)

export default request
