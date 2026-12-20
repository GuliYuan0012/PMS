<script setup>
import AppIcon from '@/components/AppIcon.vue'

/** 403 / 404 等整页错误态统一展示组件 */
defineProps({
  code: { type: [String, Number], required: true },
  title: { type: String, default: '页面异常' },
  description: { type: String, default: '' },
  icon: { type: String, default: 'compass' }
})
</script>

<template>
  <div class="error-page">
    <div class="error-card">
      <div class="error-icon">
        <AppIcon :name="icon" :size="34" />
      </div>
      <div class="error-code">{{ code }}</div>
      <h2 class="error-title">{{ title }}</h2>
      <p v-if="description" class="error-desc">{{ description }}</p>
      <div class="error-actions">
        <slot />
      </div>
    </div>
  </div>
</template>

<style scoped>
.error-page {
  min-height: calc(100vh - var(--pms-header-height));
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--pms-spacing-24) var(--pms-spacing-16);
}
.error-card {
  width: 100%;
  max-width: 520px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: var(--pms-spacing-24) var(--pms-spacing-24);
  background: var(--pms-color-surface);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-xl);
  box-shadow: var(--pms-shadow-md);
}
.error-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 68px;
  height: 68px;
  border-radius: 50%;
  color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
  border: 1px solid var(--pms-color-primary-border);
  margin-bottom: var(--pms-spacing-12);
}
.error-code {
  font-size: 64px;
  line-height: 1.05;
  font-weight: 800;
  letter-spacing: 0.04em;
  background: linear-gradient(120deg, var(--pms-color-primary), var(--pms-color-secondary));
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}
.error-title {
  margin: var(--pms-spacing-8) 0 var(--pms-spacing-8);
  font-size: var(--pms-font-size-20);
  font-weight: var(--pms-font-weight-bold);
  color: var(--pms-color-text);
}
.error-desc {
  margin: 0;
  max-width: 380px;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-14);
  line-height: var(--pms-line-height-relaxed);
}
.error-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
  margin-top: var(--pms-spacing-24);
}
@media (max-width: 575.98px) {
  .error-page {
    padding: var(--pms-spacing-16) var(--pms-spacing-12);
    align-items: flex-start;
  }
  .error-card {
    padding: var(--pms-spacing-24) var(--pms-spacing-16);
    border-radius: var(--pms-radius-lg);
  }
  .error-code { font-size: 52px; }
  .error-actions :deep(.el-button) { min-width: 120px; }
}
</style>
