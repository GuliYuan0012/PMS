<script setup>
import { useRequestLoading } from '@/composables/useRequestLoading'

const { isLoading } = useRequestLoading()
</script>

<template>
  <div v-show="isLoading" class="global-loading-bar" role="progressbar" aria-label="请求加载中">
    <span class="global-loading-bar__inner" />
  </div>
</template>

<style scoped>
.global-loading-bar {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  height: 2px;
  z-index: 3100;
  pointer-events: none;
  overflow: hidden;
}
.global-loading-bar__inner {
  display: block;
  height: 100%;
  width: 40%;
  background: linear-gradient(90deg, transparent, var(--pms-color-primary), var(--pms-color-secondary));
  animation: pms-request-loading 1.1s ease-in-out infinite;
}
@keyframes pms-request-loading {
  0% { transform: translateX(-100%); }
  100% { transform: translateX(350%); }
}
</style>
