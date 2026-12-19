import request from './request'

export function listRenovations(params) {
  return request.get('/admin/renovations/records', { params })
}

export function renovationDetail(id) {
  return request.get(`/admin/renovations/records/${id}`)
}

export function createRenovation(payload) {
  return request.post('/admin/renovations/records', payload)
}

export function updateRenovation(id, payload) {
  return request.put(`/admin/renovations/records/${id}`, payload)
}

export function deleteRenovation(id) {
  return request.delete(`/admin/renovations/records/${id}`)
}

export function reviewRenovation(id, payload) {
  return request.post(`/admin/renovations/records/${id}/review`, payload)
}

export function patrolRenovation(id, payload) {
  return request.post(`/admin/renovations/records/${id}/patrols`, payload)
}

export function renovationPatrols(id) {
  return request.get(`/admin/renovations/records/${id}/patrols`)
}

export function acceptRenovation(id, payload) {
  return request.post(`/admin/renovations/records/${id}/accept`, payload)
}

export function violationRenovation(id, payload) {
  return request.post(`/admin/renovations/records/${id}/violation`, payload)
}
