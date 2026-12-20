import request from './request'

export function myBills(status) {
  return request.get('/bills/my', { params: status ? { status } : {} })
}

export function billDetail(id) {
  return request.get(`/bills/${id}`)
}

/** 发起支付并立即完成（演示用，真实场景走支付回调）；channel 走既有接口 query 参数。 */
export async function payBill(billId, channel = 'WECHAT') {
  const payment = await request.post(`/bills/${billId}/payments`, null, { params: { channel } })
  return request.post(`/payments/${payment.id}/complete`)
}

/** 住户本人缴费流水全量（账单页退款提示用；复用现有 /payments/my 接口分页）。 */
export async function myPaymentsAll() {
  const first = await request.get('/payments/my', {
    params: { role: 'buyer', page: 1, pageSize: 50 },
    silentError: true
  })
  const all = [...(first.list || [])]
  const total = Number(first.total || all.length)
  let page = 2
  while (all.length < total && page <= 50) {
    const data = await request.get('/payments/my', {
      params: { role: 'buyer', page, pageSize: 50 },
      silentError: true
    })
    const rows = data.list || []
    if (!rows.length) break
    all.push(...rows)
    page += 1
  }
  return all
}