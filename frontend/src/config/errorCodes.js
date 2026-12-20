/**
 * 业务错误码 → 友好文案集中映射（与后端 ErrorCode 保持一致）。
 * 登录场景的特殊文案（密码错误/锁定/禁用）优先使用接口返回的具体说明。
 */
export const BUSINESS_ERROR_MESSAGES = Object.freeze({
  1001: '请补充必填信息',
  1002: '登录已失效，请重新登录',
  1003: '暂无权限执行该操作',
  2001: '当前状态不允许该操作，请刷新后重试',
  40001: '参数有误，请检查后重试',
  40002: '请求内容格式有误，请稍后重试',
  40401: '数据不存在或已被删除',
  40901: '当前状态已发生变化，请刷新后重试',
  40902: '请勿重复提交',
  42201: '操作未满足业务条件',
  42901: '操作过于频繁，请稍后再试',
  50001: '服务器开小差了，请稍后重试',
  50301: '服务暂时不可用，请稍后重试'
})

/** HTTP 状态码兜底文案（无业务码时） */
export const HTTP_STATUS_MESSAGES = Object.freeze({
  400: '请求参数有误，请检查后重试',
  401: '登录已失效，请重新登录',
  403: '暂无权限执行该操作',
  404: '请求的资源不存在或已被删除',
  405: '请求方式不被支持',
  408: '请求超时，请稍后重试',
  409: '当前状态已发生变化，请刷新后重试',
  422: '操作未满足业务条件',
  429: '操作过于频繁，请稍后再试',
  500: '服务器开小差了，请稍后重试',
  502: '网关异常，请稍后重试',
  503: '服务暂时不可用，请稍后重试',
  504: '服务响应超时，请稍后重试'
})

/** 登录接口专用兜底文案（仅当后端未返回具体原因时使用） */
export const LOGIN_FRIENDLY_MESSAGES = Object.freeze({
  1002: '学号/手机号或密码错误',
  1003: '账号暂时无法登录，请联系管理员'
})

/** 这些业务码的友好文案后可附上后端具体原因（如字段校验、业务规则说明） */
const DETAIL_CODES = new Set([1001, 2001, 40001, 40401, 40901, 40902, 42201])

/**
 * 解析最终展示文案。
 * @param {object} options
 * @param {number|string} [options.code] 业务码
 * @param {number} [options.status] HTTP 状态码
 * @param {string} [options.message] 后端消息
 * @param {boolean} [options.login] 是否登录接口（优先展示后端具体原因）
 * @param {boolean} [options.network] 是否无响应（网络异常）
 * @param {boolean} [options.timeout] 是否超时
 */
export function resolveErrorMessage({ code, status, message, login = false, network = false, timeout = false } = {}) {
  if (timeout) return '请求超时，请稍后重试'
  if (network) return '网络异常，请检查网络连接或稍后重试'

  const numericCode = code === null || code === undefined || code === '' ? null : Number(code)
  const backendMessage = typeof message === 'string' ? message.trim() : ''

  if (login) {
    // 登录失败要展示具体原因（统一失败文案/账号锁定分钟数/账号禁用）
    if (backendMessage) return backendMessage
    if (numericCode !== null && LOGIN_FRIENDLY_MESSAGES[numericCode]) {
      return LOGIN_FRIENDLY_MESSAGES[numericCode]
    }
    if (status === 401) return LOGIN_FRIENDLY_MESSAGES[1002]
    if (status === 403) return LOGIN_FRIENDLY_MESSAGES[1003]
  }

  if (numericCode !== null && BUSINESS_ERROR_MESSAGES[numericCode]) {
    const friendly = BUSINESS_ERROR_MESSAGES[numericCode]
    if (DETAIL_CODES.has(numericCode) && backendMessage && backendMessage !== friendly) {
      return `${friendly}：${backendMessage}`
    }
    return friendly
  }

  if (status && HTTP_STATUS_MESSAGES[status]) return HTTP_STATUS_MESSAGES[status]
  if (backendMessage) return backendMessage
  return '操作失败，请稍后重试'
}

/** 供页面/文档查看的完整错误码映射 */
export const ERROR_CODE_MESSAGES = BUSINESS_ERROR_MESSAGES
