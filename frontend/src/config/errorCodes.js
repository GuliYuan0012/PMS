/**
 * 业务错误码 → 友好文案集中映射（与后端 ErrorCode 保持一致）。
 *
 * 规则：
 * - 住户端与管理端共用业务码映射；管理端技术错误额外附带 requestId 便于反馈。
 * - 登录场景优先展示后端的具体原因（密码错误/锁定/禁用）。
 * - 42201 对「房间未结清账单」给出专用文案；其他业务规则保留后端的具体中文说明。
 * - 技术错误统一为「系统开小差了，请稍后重试」。
 */
export const TECHNICAL_ERROR_MESSAGE = '系统开小差了，请稍后重试'
export const OPERATION_TOO_FAST_MESSAGE = '操作太快了，请稍后再试'
export const ROOM_UNPAID_BILL_MESSAGE = '该房间还有未结清账单，暂时不能操作'

export const BUSINESS_ERROR_MESSAGES = Object.freeze({
  1001: '请把必填项填写完整',
  1002: '登录已失效，请重新登录',
  1003: '你现在没有权限执行这个操作',
  2001: '当前状态不能执行这个操作，请刷新页面后再试',
  40001: '填写的信息有误，请检查后再提交',
  40002: TECHNICAL_ERROR_MESSAGE,
  40401: '要找的数据不存在或已被删除',
  409: OPERATION_TOO_FAST_MESSAGE,
  40901: OPERATION_TOO_FAST_MESSAGE,
  40902: OPERATION_TOO_FAST_MESSAGE,
  42201: ROOM_UNPAID_BILL_MESSAGE,
  42901: OPERATION_TOO_FAST_MESSAGE,
  50001: TECHNICAL_ERROR_MESSAGE,
  50301: TECHNICAL_ERROR_MESSAGE
})

/** HTTP 状态码兜底文案（无业务码时） */
export const HTTP_STATUS_MESSAGES = Object.freeze({
  400: '填写的信息有误，请检查后再提交',
  401: '登录已失效，请重新登录',
  403: '你现在没有权限执行这个操作',
  404: '要找的内容不存在或已被删除',
  405: '这个操作暂不支持，请刷新页面后再试',
  408: '请求超时，请稍后重试',
  409: OPERATION_TOO_FAST_MESSAGE,
  422: '填写的信息有误，请检查后再提交',
  429: OPERATION_TOO_FAST_MESSAGE,
  500: TECHNICAL_ERROR_MESSAGE,
  502: TECHNICAL_ERROR_MESSAGE,
  503: TECHNICAL_ERROR_MESSAGE,
  504: TECHNICAL_ERROR_MESSAGE
})

/** 登录接口专用兜底文案（仅当后端未返回具体原因时使用） */
export const LOGIN_FRIENDLY_MESSAGES = Object.freeze({
  1002: '手机号/学号或密码不对，请检查后再试',
  1003: '账号暂时无法登录，请联系物业管理员'
})

/** 这些业务码的友好文案后可附上后端具体原因（仅保留中文业务说明，不带字段名/状态码） */
const DETAIL_CODES = new Set([1001, 40401])

/** 技术类业务码 */
const TECHNICAL_CODES = new Set([40002, 50001, 50301])

/** 给管理端技术错误追加 requestId；住户端不显示 */
function withRequestId(message, { audience = 'resident', requestId = '', technical = false } = {}) {
  const id = requestId === null || requestId === undefined ? '' : String(requestId).trim().slice(0, 80)
  if (technical && audience === 'admin' && id) {
    return `${message}（requestId：${id}）`
  }
  return message
}

/**
 * 解析最终展示文案。
 * @param {object} options
 * @param {number|string} [options.code] 业务码
 * @param {number} [options.status] HTTP 状态码
 * @param {string} [options.message] 后端消息
 * @param {boolean} [options.login] 是否登录接口（优先展示后端具体原因）
 * @param {boolean} [options.network] 是否无响应（网络异常）
 * @param {boolean} [options.timeout] 是否超时
 * @param {'resident'|'admin'} [options.audience] 当前用户端；管理端技术错误才显示 requestId
 * @param {string} [options.requestId] 后端响应头 X-Request-Id
 * @param {boolean} [options.technical] 是否明确为技术错误（如响应格式异常）
 */
export function resolveErrorMessage({
  code,
  status,
  message,
  login = false,
  network = false,
  timeout = false,
  audience = 'resident',
  requestId = '',
  technical = false
} = {}) {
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

  // 409（并发/重复提交/操作过快）：HTTP 409 优先按统一提示，避免暴露状态机细节
  if (status === 409) {
    return withRequestId(OPERATION_TOO_FAST_MESSAGE, { audience, requestId })
  }

  // 42201 专用：房间未结清账单；其他业务规则保留后端中文说明
  if (numericCode === 42201) {
    if (!backendMessage || /未结清|账单|业务规则不满足/.test(backendMessage)) {
      return ROOM_UNPAID_BILL_MESSAGE
    }
    return backendMessage
  }

  if (numericCode !== null && BUSINESS_ERROR_MESSAGES[numericCode]) {
    if (TECHNICAL_CODES.has(numericCode)) {
      return withRequestId(TECHNICAL_ERROR_MESSAGE, { audience, requestId, technical: true })
    }
    const friendly = BUSINESS_ERROR_MESSAGES[numericCode]
    if (DETAIL_CODES.has(numericCode) && backendMessage && backendMessage !== friendly) {
      return `${friendly}：${backendMessage}`
    }
    return friendly
  }

  if (status && HTTP_STATUS_MESSAGES[status]) {
    const msg = HTTP_STATUS_MESSAGES[status]
    return withRequestId(msg, { audience, requestId, technical: status >= 500 })
  }

  if (technical || status >= 500) {
    return withRequestId(TECHNICAL_ERROR_MESSAGE, { audience, requestId, technical: true })
  }

  if (backendMessage) return backendMessage
  return withRequestId(TECHNICAL_ERROR_MESSAGE, { audience, requestId, technical: true })
}

/** 供页面/文档查看的完整错误码映射 */
export const ERROR_CODE_MESSAGES = BUSINESS_ERROR_MESSAGES

export function isTechnicalErrorCode(code) {
  return code !== null && code !== undefined && TECHNICAL_CODES.has(Number(code))
}
