import request from './request'

/** 待受理工单 */
export function pendingOrders(page = 1, pageSize = 20, category, keyword) {
  return request.get('/admin/repair-orders', { params: { page, pageSize, category, keyword } })
}

export function approveOrder(id, assigneeId) {
  return request.post(`/admin/repair-orders/${id}/approve`, { assigneeId })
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