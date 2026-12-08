/**
 * 通用工具方法（骨架阶段仅保留最常用的两个）。
 */

/** 将后端返回的"分"转成可展示的金额字符串，如 12500 -> "125.00"。 */
export function fenToYuan(fen) {
  if (fen === null || fen === undefined) return '0.00'
  return (Number(fen) / 100).toFixed(2)
}

/** 格式化为 yyyy-MM-dd HH:mm，入参需为 ISO-8601 字符串。 */
export function formatDateTime(iso) {
  if (!iso) return ''
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return iso
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}
