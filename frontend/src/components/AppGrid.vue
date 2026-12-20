<script setup>
import { computed } from 'vue'

/**
 * 响应式栅格：基于 CSS Grid。
 * cols 为 xs 列数；sm/md/lg/xl 为对应断点及以上列数（缺省回退到更小断点）。
 * gap 支持令牌键：4/8/12/16/24 或 sm/md/lg。
 */
const props = defineProps({
  cols: { type: [Number, String], default: 1 },
  sm: { type: [Number, String], default: null },
  md: { type: [Number, String], default: null },
  lg: { type: [Number, String], default: null },
  xl: { type: [Number, String], default: null },
  gap: { type: [Number, String], default: 'md' },
  as: { type: String, default: 'div' }
})

const GAPS = {
  '4': 'var(--pms-spacing-4)',
  '8': 'var(--pms-spacing-8)',
  '12': 'var(--pms-spacing-12)',
  '16': 'var(--pms-spacing-16)',
  '24': 'var(--pms-spacing-24)',
  sm: 'var(--pms-spacing-8)',
  md: 'var(--pms-spacing-16)',
  lg: 'var(--pms-spacing-24)'
}

const style = computed(() => {
  const smCols = props.sm ?? props.cols
  const mdCols = props.md ?? smCols
  const lgCols = props.lg ?? mdCols
  const xlCols = props.xl ?? lgCols
  return {
    '--pms-grid-cols-xs': props.cols,
    '--pms-grid-cols-sm': smCols,
    '--pms-grid-cols-md': mdCols,
    '--pms-grid-cols-lg': lgCols,
    '--pms-grid-cols-xl': xlCols,
    '--pms-grid-gap': GAPS[String(props.gap)] || GAPS.md
  }
})
</script>

<template>
  <component :is="as" class="pms-grid" :style="style">
    <slot />
  </component>
</template>

<style scoped>
.pms-grid {
  display: grid;
  gap: var(--pms-grid-gap, var(--pms-spacing-16));
  grid-template-columns: repeat(var(--pms-grid-cols-xs, 1), minmax(0, 1fr));
}
@media (min-width: 576px) {
  .pms-grid {
    grid-template-columns: repeat(var(--pms-grid-cols-sm, var(--pms-grid-cols-xs, 1)), minmax(0, 1fr));
  }
}
@media (min-width: 768px) {
  .pms-grid {
    grid-template-columns: repeat(var(--pms-grid-cols-md, var(--pms-grid-cols-sm, 1)), minmax(0, 1fr));
  }
}
@media (min-width: 992px) {
  .pms-grid {
    grid-template-columns: repeat(var(--pms-grid-cols-lg, var(--pms-grid-cols-md, 1)), minmax(0, 1fr));
  }
}
@media (min-width: 1200px) {
  .pms-grid {
    grid-template-columns: repeat(var(--pms-grid-cols-xl, var(--pms-grid-cols-lg, 1)), minmax(0, 1fr));
  }
}
</style>
