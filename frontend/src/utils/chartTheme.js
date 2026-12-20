/** 图表统一配色：从设计令牌（CSS 变量）读取，沿用状态色板语义 */
export function cssVar(name, fallback) {
  if (typeof window === 'undefined' || typeof document === 'undefined') return fallback
  const value = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  return value || fallback
}

export function getChartPalette() {
  return {
    primary: cssVar('--pms-color-primary', '#2f6bff'),
    primarySoft: cssVar('--pms-color-primary-light-3', '#6b93ff'),
    primaryLight: cssVar('--pms-color-primary-light-7', '#cfdcff'),
    secondary: cssVar('--pms-color-secondary', '#7c3aed'),
    success: cssVar('--pms-color-success', '#16a34a'),
    warning: cssVar('--pms-color-warning', '#d97706'),
    danger: cssVar('--pms-color-danger', '#dc2626'),
    info: cssVar('--pms-color-info', '#64748b'),
    text: cssVar('--pms-color-text', '#1f2937'),
    textSecondary: cssVar('--pms-color-text-secondary', '#4b5563'),
    muted: cssVar('--pms-color-text-muted', '#6b7280'),
    border: cssVar('--pms-color-border', '#e5e9f2'),
    surface: cssVar('--pms-color-surface', '#ffffff'),
    grid: 'rgba(148, 163, 184, 0.18)',
    fontFamily: cssVar('--pms-font-family', 'PingFang SC, Microsoft YaHei, sans-serif')
  }
}

/** 状态色板 tone → 图表颜色 */
export function toneColor(tone, palette) {
  const map = {
    primary: palette.primary,
    secondary: palette.secondary,
    success: palette.success,
    warning: palette.warning,
    danger: palette.danger,
    info: palette.info,
    neutral: palette.muted
  }
  return map[tone] || palette.primary
}
