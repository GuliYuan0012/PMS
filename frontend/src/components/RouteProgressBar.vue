<script setup>
import { useRouteProgress } from '@/composables/useRouteProgress'

const progress = useRouteProgress()
</script>

<template>
  <div
    v-show="progress.visible"
    class="route-progress"
    :style="{ width: progress.percent + '%' }"
    role="progressbar"
    aria-label="页面加载中"
  />
</template>

<style scoped>
.route-progress {
  position: fixed;
  top: 0;
  left: 0;
  height: 3px;
  z-index: 3200;
  background: linear-gradient(90deg, var(--pms-color-primary), var(--pms-color-secondary));
  box-shadow: 0 0 8px rgba(47, 107, 255, 0.45);
  border-radius: 0 2px 2px 0;
  transition: width 0.18s ease;
  pointer-events: none;
}
</style>
