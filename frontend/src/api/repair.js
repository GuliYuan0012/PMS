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