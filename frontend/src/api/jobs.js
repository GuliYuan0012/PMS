import request from './request'

export function listJobs() {
  return request.get('/admin/jobs')
}

export function getJobRuns(jobName, limit = 20) {
  return request.get(`/admin/jobs/${encodeURIComponent(jobName)}/runs`, { params: { limit } })
}

export function triggerJob(jobName) {
  return request.post(`/admin/jobs/${encodeURIComponent(jobName)}/run`)
}
