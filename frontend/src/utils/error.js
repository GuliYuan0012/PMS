import { resolveErrorMessage, TECHNICAL_ERROR_MESSAGE } from '@/config/errorCodes'

const USER_KEY = 'pms_user'

/** 当前登录角色对应的文案场景：STAFF/ADMIN → admin；其他 → resident */
export function currentAudience() {
  try {
    const user = JSON.parse(localStorage.getItem(USER_KEY) || 'null')
    if (user && (user.role === 'STAFF' || user.role === 'ADMIN')) return 'admin'
  } catch {
    // ignore malformed storage
  }
  return 'resident'
}

/** 兼容 AxiosHeaders、Fetch Headers 与普通对象的大小写不敏感头读取 */
export function headerValue(headers, name) {
  if (!headers) return ''
  const lower = String(name).toLowerCase()
  try {
    if (typeof headers.get === 'function') {
      return headers.get(name) || headers.get(lower) || ''
    }
  } catch {
    // ignore
  }
  if (typeof headers === 'object') {
    for (const key of Object.keys(headers)) {
      if (key.toLowerCase() === lower) return headers[key] || ''
    }
  }
  return ''
}

export function requestIdOf(responseOrError) {
  const response = responseOrError?.response || responseOrError
  return headerValue(response?.headers, 'x-request-id')
}

/** 解析业务错误对象（request.js 拦截器已经附带 friendlyMessage） */
export function friendlyError(error, { audience = currentAudience() } = {}) {
  if (!error) return TECHNICAL_ERROR_MESSAGE
  if (error.friendlyMessage) return error.friendlyMessage
  const response = error.response
  if (response) {
    const body = response.data || {}
    return resolveErrorMessage({
      code: body.code,
      status: response.status,
      message: body.message,
      audience,
      requestId: requestIdOf(error)
    })
  }
  return TECHNICAL_ERROR_MESSAGE
}

/** 解析 fetch 失败响应：保留 JSON 业务说明/requestId，再走统一映射 */
export async function resolveFetchFailure(resp, { audience = currentAudience() } = {}) {
  let body = null
  try {
    const text = await resp.clone().text()
    if (text) body = JSON.parse(text)
  } catch {
    body = null
  }
  const requestId = headerValue(resp.headers, 'x-request-id')
  const message = resolveErrorMessage({
    code: body?.code,
    status: resp.status,
    message: body?.message,
    audience,
    requestId
  })
  const error = new Error(message)
  error.friendlyMessage = message
  error.requestId = requestId
  error.response = { status: resp.status, data: body, headers: resp.headers }
  return error
}
