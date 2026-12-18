import request from './request'

// ---------- 设备台账 ----------
export function listDevices(params) {
  return request.get('/admin/devices', { params })
}

export function warrantyExpiring(params) {
  return request.get('/admin/devices/warranty-expiring', { params })
}

export function deviceDetail(id) {
  return request.get(`/admin/devices/${id}`)
}

export function createDevice(payload) {
  return request.post('/admin/devices', payload)
}

export function updateDevice(id, payload) {
  return request.put(`/admin/devices/${id}`, payload)
}

export function changeDeviceStatus(id, status) {
  return request.patch(`/admin/devices/${id}/status`, { status })
}

export function deleteDevice(id) {
  return request.delete(`/admin/devices/${id}`)
}
