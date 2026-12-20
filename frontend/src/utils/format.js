/** 金额（分）→ 展示文本 */
export function formatMoney(fen, { symbol = true, dash = '—' } = {}) {
  if (fen === null || fen === undefined || fen === '' || Number.isNaN(Number(fen))) return dash
  const value = Number(fen) / 100
  return symbol ? `¥${value.toFixed(2)}` : value.toFixed(2)
}

/** 时间 → YYYY-MM-DD HH:mm:ss（去掉 T，截取到秒） */
export function formatDateTime(value, { dash = '—' } = {}) {
  if (value === null || value === undefined || value === '') return dash
  const s = String(value).replace('T', ' ')
  return s.length >= 19 ? s.slice(0, 19) : s
}

/** 日期 → YYYY-MM-DD */
export function formatDate(value, { dash = '—' } = {}) {
  if (value === null || value === undefined || value === '') return dash
  return String(value).slice(0, 10)
}
