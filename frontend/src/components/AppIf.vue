<script setup>
/**
 * 条件渲染封装：when 为真渲染默认插槽，否则渲染 fallback 插槽（可选）。
 * 适合按钮级权限、断点条件、功能开关等场景。
 */
defineProps({
  when: { type: Boolean, default: false }
})
</script>

<template>
  <slot v-if="when" />
  <slot v-else name="fallback" />
</template>
