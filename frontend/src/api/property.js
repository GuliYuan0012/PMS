import request, { TOKEN_KEY } from './request'
import { resolveFetchFailure } from '@/utils/error'

/** 房产层级树（小区 → 楼栋 → 单元 → 房间） */
export function getPropertyTree(projectId) {
  return request.get('/admin/properties/tree', {
    params: projectId ? { projectId } : {}
  })
}

// ---------- 楼栋 ----------
export function createBuilding(payload) {
  return request.post('/admin/properties/buildings', payload)
}

export function updateBuilding(id, payload) {
  return request.put(`/admin/properties/buildings/${id}`, payload)
}

export function deleteBuilding(id) {
  return request.delete(`/admin/properties/buildings/${id}`)
}

// ---------- 单元 ----------
export function createUnit(buildingId, name) {
  return request.post('/admin/properties/units', { buildingId, name })
}

export function deleteUnit(id) {
  return request.delete(`/admin/properties/units/${id}`)
}

// ---------- 房间 ----------
export function listRooms(unitId, page = 1, pageSize = 10) {
  return request.get(`/admin/properties/units/${unitId}/rooms`, {
    params: { page, pageSize }
  })
}

export function createRoom(payload) {
  return request.post('/admin/properties/rooms', payload)
}

export function updateRoom(id, payload) {
  return request.put(`/admin/properties/rooms/${id}`, payload)
}

export function deleteRoom(id) {
  return request.delete(`/admin/properties/rooms/${id}`)
}

// ---------- Excel 导入 ----------
export function importRooms(unitId, file) {
  const fd = new FormData()
  fd.append('file', file)
  return request.post(`/admin/properties/rooms/import?unitId=${unitId}`, fd, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

/** 下载导入模板（带 Authorization，浏览器直接打开会 401） */
export async function downloadRoomTemplate() {
  const token = localStorage.getItem(TOKEN_KEY)
  const resp = await fetch('/api/admin/properties/rooms/template', {
    headers: token ? { Authorization: `Bearer ${token}` } : {}
  })
  if (!resp.ok) {
    throw await resolveFetchFailure(resp, { audience: 'admin' })
  }
  const blob = await resp.blob()
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = 'room-import-template.xlsx'
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}
