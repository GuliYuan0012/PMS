import request from './request'

/** 待受理工单 */
export function pendingOrders(page = 1, pageSize = 20, category, keyword) {
  return request.get('/admin/repair-orders', { params: { page, pageSize, category, keyword } })
}

/** 工单池列表（既有接口，status 为单个状态；全部/多状态由页面聚合） */
export function adminOrderList(params) {
  return request.get('/admin/repair-orders', { params })
}

export function approveOrder(id, assigneeId) {
  // 后端既有接口用 @RequestParam 接收 assigneeId，走 query 才能真正指定维修工
  return request.post(`/admin/repair-orders/${id}/approve`, null, {
    params: assigneeId ? { assigneeId } : {}
  })
}

export function rejectOrder(id, reason) {
  return request.post(`/admin/repair-orders/${id}/reject`, { reason })
}

/** 支付流水（员工视角：全部） */
export function paymentList(page = 1, pageSize = 20) {
  return request.get('/payments/my', { params: { role: 'seller', page, pageSize } })
}

export function confirmPayment(id) {
  return request.post(`/admin/payments/${id}/confirm`)
}

export function rejectPayment(id, reason) {
  return request.post(`/admin/payments/${id}/reject`, { reason })
}
/** 缴费流水全量（工作台/状态筛选聚合用；复用现有 /payments/my 接口分页拉取） */
export async function sellerPaymentsAll() {
  const first = await paymentList(1, 50)
  const all = [...(first.list || [])]
  const total = Number(first.total || all.length)
  let page = 2
  while (all.length < total && page <= 50) {
    const data = await paymentList(page, 50)
    const rows = data.list || []
    if (!rows.length) break
    all.push(...rows)
    page += 1
  }
  return all
}
