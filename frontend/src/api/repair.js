import request from './request'

export function listRepairOrders(params) {
  return request.get('/repair-orders', { params })
}

export function createRepairOrder(payload) {
  return request.post('/repair-orders', payload)
}

export function cancelRepairOrder(id) {
  return request.post(`/repair-orders/${id}/cancel`)
}

export function fetchMyScore() {
  return request.get('/me/score')
}
/** 提交工单评价（评分 1~5，内容 ≤200 字） */
export function createReview(orderId, payload) {
  return request.post(`/repair-orders/${orderId}/reviews`, payload)
}

/** 当前用户已完成且未评价的工单 */
export function reviewableOrders() {
  return request.get('/repair-orders/reviewable')
}

/** 当前用户已完成且已评价的工单（住户端已评价展示） */
export function reviewedOrders() {
  return request.get('/repair-orders/reviewed')
}
