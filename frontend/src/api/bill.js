import request from './request'

export function myBills(status) {
  return request.get('/bills/my', { params: status ? { status } : {} })
}

export function billDetail(id) {
  return request.get(`/bills/${id}`)
}

/** 发起支付并立即完成（演示用，真实场景走支付回调）。 */
export async function payBill(billId) {
  const payment = await request.post(`/bills/${billId}/payments`, { channel: 'WECHAT' })
  return request.post(`/payments/${payment.id}/complete`)
}