import { ref } from 'vue'

/** 手机端可直接处理的管理页（工单管理 / 费用管理 / 访客审核） */
export const MOBILE_EDITABLE_ADMIN_PATHS = Object.freeze([
  '/admin/orders',
  '/admin/bills',
  '/admin/visitors'
])

/** 当前是否处于“管理页手机端只读”模式（request.js 拦截写请求 + 页面提示） */
export const mobileReadonly = ref(false)

export function setMobileReadonly(value) {
  mobileReadonly.value = Boolean(value)
}

/**
 * 判断路由是否进入管理页手机端只读模式：
 * STAFF/ADMIN + 移动端 + /admin/* 且不属于三个可编辑页面。
 */
export function isMobileReadonlyRoute(path, role, isMobile) {
  if (!isMobile) return false
  if (role !== 'STAFF' && role !== 'ADMIN') return false
  const p = String(path || '')
  if (!p.startsWith('/admin')) return false
  return !MOBILE_EDITABLE_ADMIN_PATHS.some((editable) => p === editable || p.startsWith(`${editable}/`))
}
