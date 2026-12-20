import { computed, onMounted, ref } from 'vue'
import { BREAKPOINTS, resolveBreakpoint } from '@/config/breakpoints'

function currentWidth() {
  return typeof window === 'undefined' ? BREAKPOINTS.xl : window.innerWidth
}

// 全局共享宽度，多个组件只注册一次 resize 监听
const width = ref(currentWidth())
let listening = false

function onResize() {
  width.value = currentWidth()
}

function ensureListener() {
  if (listening || typeof window === 'undefined') return
  window.addEventListener('resize', onResize, { passive: true })
  listening = true
}

/**
 * 响应式断点 composable。
 * 断点：xs < 576 ≤ sm < 768 ≤ md < 992 ≤ lg < 1200 ≤ xl
 * 布局：isDesktop(≥992 常驻侧栏) / isTablet(768~991 图标栏) / isMobile(<768 抽屉+单列)
 */
export function useBreakpoint() {
  onMounted(() => {
    ensureListener()
    width.value = currentWidth()
  })

  const breakpoint = computed(() => resolveBreakpoint(width.value))
  return {
    width,
    breakpoint,
    isXs: computed(() => breakpoint.value === 'xs'),
    isSm: computed(() => breakpoint.value === 'sm'),
    isMd: computed(() => breakpoint.value === 'md'),
    isLg: computed(() => breakpoint.value === 'lg'),
    isXl: computed(() => breakpoint.value === 'xl'),
    isUpSm: computed(() => width.value >= BREAKPOINTS.sm),
    isUpMd: computed(() => width.value >= BREAKPOINTS.md),
    isUpLg: computed(() => width.value >= BREAKPOINTS.lg),
    isUpXl: computed(() => width.value >= BREAKPOINTS.xl),
    // 布局档位
    isMobile: computed(() => width.value < BREAKPOINTS.md),
    isTablet: computed(() => width.value >= BREAKPOINTS.md && width.value < BREAKPOINTS.lg),
    isDesktop: computed(() => width.value >= BREAKPOINTS.lg)
  }
}
