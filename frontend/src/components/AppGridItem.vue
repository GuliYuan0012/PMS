<script setup>
import { computed } from 'vue'

/**
 * 栅格单元：跨列数 span 为 xs 值；sm/md/lg/xl 为对应断点及以上的跨列数。
 */
const props = defineProps({
  span: { type: [Number, String], default: 'auto' },
  sm: { type: [Number, String], default: null },
  md: { type: [Number, String], default: null },
  lg: { type: [Number, String], default: null },
  xl: { type: [Number, String], default: null },
  as: { type: String, default: 'div' }
})

const style = computed(() => {
  const toCol = (v) => (v === 'auto' || v == null ? 'auto' : `span ${v}`)
  const smSpan = props.sm ?? props.span
  const mdSpan = props.md ?? smSpan
  const lgSpan = props.lg ?? mdSpan
  const xlSpan = props.xl ?? lgSpan
  return {
    '--pms-grid-span-xs': toCol(props.span),
    '--pms-grid-span-sm': toCol(smSpan),
    '--pms-grid-span-md': toCol(mdSpan),
    '--pms-grid-span-lg': toCol(lgSpan),
    '--pms-grid-span-xl': toCol(xlSpan)
  }
})
</script>

<template>
  <component :is="as" class="pms-grid-item" :style="style">
    <slot />
  </component>
</template>

<style scoped>
.pms-grid-item {
  min-width: 0;
  grid-column: var(--pms-grid-span-xs, auto);
}
@media (min-width: 576px) {
  .pms-grid-item { grid-column: var(--pms-grid-span-sm, var(--pms-grid-span-xs, auto)); }
}
@media (min-width: 768px) {
  .pms-grid-item { grid-column: var(--pms-grid-span-md, var(--pms-grid-span-sm, auto)); }
}
@media (min-width: 992px) {
  .pms-grid-item { grid-column: var(--pms-grid-span-lg, var(--pms-grid-span-md, auto)); }
}
@media (min-width: 1200px) {
  .pms-grid-item { grid-column: var(--pms-grid-span-xl, var(--pms-grid-span-lg, auto)); }
}
</style>
