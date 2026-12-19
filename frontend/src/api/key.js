import request from './request'

export function listKeyRecords(params) {
  return request.get('/admin/keys/records', { params })
}

export function overdueKeyRecords() {
  return request.get('/admin/keys/records/overdue')
}

export function registerKey(payload) {
  return request.post('/admin/keys/records', payload)
}

export function updateKey(id, payload) {
  return request.put(`/admin/keys/records/${id}`, payload)
}

export function deleteKey(id) {
  return request.delete(`/admin/keys/records/${id}`)
}

export function borrowKey(id, payload) {
  return request.post(`/admin/keys/records/${id}/borrow`, payload)
}

export function returnKey(id, quantity) {
  return request.post(`/admin/keys/records/${id}/return`, quantity ? { quantity } : {})
}
