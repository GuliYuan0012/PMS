import request from './request'

export function listLeaseContracts(params) {
  return request.get('/admin/lease/contracts', { params })
}

export function expiringLeaseContracts(params) {
  return request.get('/admin/lease/contracts/expiring', { params })
}

export function leaseContractDetail(id) {
  return request.get(`/admin/lease/contracts/${id}`)
}

export function createLeaseContract(payload) {
  return request.post('/admin/lease/contracts', payload)
}

export function updateLeaseContract(id, payload) {
  return request.put(`/admin/lease/contracts/${id}`, payload)
}

export function terminateLeaseContract(id) {
  return request.post(`/admin/lease/contracts/${id}/terminate`)
}

export function generateLeaseBills(id) {
  return request.post(`/admin/lease/contracts/${id}/generate-bills`)
}

export function deleteLeaseContract(id) {
  return request.delete(`/admin/lease/contracts/${id}`)
}
