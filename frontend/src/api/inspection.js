import request from './request'

// ---------- 巡检计划 ----------
export function listPlans(params) {
  return request.get('/admin/inspection/plans', { params })
}

export function planDetail(id) {
  return request.get(`/admin/inspection/plans/${id}`)
}

export function createPlan(payload) {
  return request.post('/admin/inspection/plans', payload)
}

export function updatePlan(id, payload) {
  return request.put(`/admin/inspection/plans/${id}`, payload)
}

export function changePlanStatus(id, status) {
  return request.patch(`/admin/inspection/plans/${id}/status`, { status })
}

export function deletePlan(id) {
  return request.delete(`/admin/inspection/plans/${id}`)
}

export function generatePlanTasks(id) {
  return request.post(`/admin/inspection/plans/${id}/generate`)
}

export function generateAllTasks() {
  return request.post('/admin/inspection/generate')
}

// ---------- 巡检任务 ----------
export function listTasks(params) {
  return request.get('/admin/inspection/tasks', { params })
}

// ---------- 巡检记录 ----------
export function listRecords(params) {
  return request.get('/admin/inspection/records', { params })
}

export function submitRecord(payload) {
  return request.post('/admin/inspection/records', payload)
}
