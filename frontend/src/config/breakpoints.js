/**
 * 断点配置（JS 侧，与 styles/breakpoints.css 保持一致）
 * xs < 576 ≤ sm < 768 ≤ md < 992 ≤ lg < 1200 ≤ xl
 */
export const BREAKPOINTS = Object.freeze({
  xs: 0,
  sm: 576,
  md: 768,
  lg: 992,
  xl: 1200
})

/** 各断点最小宽度（px） */
export const MIN_WIDTH = Object.freeze({
  xs: 0,
  sm: BREAKPOINTS.sm,
  md: BREAKPOINTS.md,
  lg: BREAKPOINTS.lg,
  xl: BREAKPOINTS.xl
})

/** 媒体查询字符串，供 matchMedia 或样式逻辑使用 */
export const MEDIA = Object.freeze({
  xs: `(max-width: ${BREAKPOINTS.sm - 0.02}px)`,
  sm: `(min-width: ${BREAKPOINTS.sm}px) and (max-width: ${BREAKPOINTS.md - 0.02}px)`,
  md: `(min-width: ${BREAKPOINTS.md}px) and (max-width: ${BREAKPOINTS.lg - 0.02}px)`,
  lg: `(min-width: ${BREAKPOINTS.lg}px) and (max-width: ${BREAKPOINTS.xl - 0.02}px)`,
  xl: `(min-width: ${BREAKPOINTS.xl}px)`,
  upSm: `(min-width: ${BREAKPOINTS.sm}px)`,
  upMd: `(min-width: ${BREAKPOINTS.md}px)`,
  upLg: `(min-width: ${BREAKPOINTS.lg}px)`,
  upXl: `(min-width: ${BREAKPOINTS.xl}px)`,
  mobile: `(max-width: ${BREAKPOINTS.md - 0.02}px)`,
  tablet: `(min-width: ${BREAKPOINTS.md}px) and (max-width: ${BREAKPOINTS.lg - 0.02}px)`,
  desktop: `(min-width: ${BREAKPOINTS.lg}px)`
})

/** 布局策略：≥992 常驻侧栏；768~991 折叠图标栏；<768 抽屉 + 单列 */
export const LAYOUT = Object.freeze({
  drawerMaxWidth: BREAKPOINTS.md - 1,
  railMinWidth: BREAKPOINTS.md,
  railMaxWidth: BREAKPOINTS.lg - 1,
  sidebarMinWidth: BREAKPOINTS.lg
})

/** 当前断点名称（传入窗口宽度 px） */
export function resolveBreakpoint(width = 0) {
  if (width >= BREAKPOINTS.xl) return 'xl'
  if (width >= BREAKPOINTS.lg) return 'lg'
  if (width >= BREAKPOINTS.md) return 'md'
  if (width >= BREAKPOINTS.sm) return 'sm'
  return 'xs'
}

export const BREAKPOINT_LABELS = Object.freeze({
  xs: 'xs < 576',
  sm: 'sm ≥ 576',
  md: 'md ≥ 768',
  lg: 'lg ≥ 992',
  xl: 'xl ≥ 1200'
})
