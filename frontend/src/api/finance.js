import request, { TOKEN_KEY } from './request'
import { resolveFetchFailure } from '@/utils/error'

/** 财务报表聚合数据 */
export function getFinanceReport(params) {
  return request.get('/admin/finance/report', { params })
}

/** 导出财务报表（多工作表 xlsx，按后端 Content-Disposition 文件名下载） */
export async function downloadFinanceReport(params) {
  const token = localStorage.getItem(TOKEN_KEY)
  const query = new URLSearchParams()
  Object.entries(params || {}).forEach(([k, v]) => {
    if (v !== null && v !== undefined && v !== '') query.append(k, v)
  })
  const resp = await fetch(`/api/admin/finance/report/export?${query.toString()}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {}
  })
  if (!resp.ok) {
    throw await resolveFetchFailure(resp, { audience: 'admin' })
  }
  const blob = await resp.blob()
  let fileName = 'finance-report.xlsx'
  const encoded = resp.headers.get('X-Export-Filename')
  if (encoded) {
    try {
      fileName = decodeURIComponent(encoded)
    } catch {
      // ignore
    }
  }
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}
