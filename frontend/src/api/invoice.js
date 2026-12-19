import request from './request'

// ---------- 住户端 ----------
export function applyInvoice(payload) {
  return request.post('/invoices', payload)
}

export function myInvoices(params) {
  return request.get('/invoices/my', { params })
}

// ---------- 管理端 ----------
export function adminInvoices(params) {
  return request.get('/admin/invoices', { params })
}

export function adminInvoiceDetail(id) {
  return request.get(`/admin/invoices/${id}`)
}

export function issueInvoice(id, invoiceNo) {
  return request.post(`/admin/invoices/${id}/issue`, { invoiceNo })
}

export function cancelInvoice(id, remark) {
  return request.post(`/admin/invoices/${id}/cancel`, { remark })
}
