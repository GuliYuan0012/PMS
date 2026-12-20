<script setup>
import AppIcon from '@/components/AppIcon.vue'

/** 个人中心快捷入口卡片（消息 / 账单 / 工单） */
defineProps({
  title: { type: String, required: true },
  description: { type: String, default: '' },
  icon: { type: String, default: 'bell' },
  badge: { type: [Number, String], default: 0 }
})
defineEmits(['click'])
</script>

<template>
  <button type="button" class="quick-entry" @click="$emit('click')">
    <span class="qe-icon"><AppIcon :name="icon" :size="20" /></span>
    <span class="qe-body">
      <span class="qe-title-row">
        <span class="qe-title">{{ title }}</span>
        <span v-if="Number(badge) > 0" class="qe-badge">{{ Number(badge) > 99 ? '99+' : badge }}</span>
      </span>
      <span class="qe-desc">{{ description }}</span>
    </span>
    <AppIcon name="chevron-right" :size="16" class="qe-arrow" />
  </button>
</template>

<style scoped>
.quick-entry {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-12);
  width: 100%;
  padding: var(--pms-spacing-12);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
  text-align: left;
  cursor: pointer;
  transition: border-color var(--pms-transition-fast), box-shadow var(--pms-transition-fast),
    transform var(--pms-transition-fast);
  min-width: 0;
}
.quick-entry:hover {
  border-color: var(--pms-color-primary-border);
  box-shadow: var(--pms-shadow-sm);
  transform: translateY(-1px);
}
.quick-entry:focus-visible {
  outline: 2px solid var(--pms-color-primary);
  outline-offset: 2px;
}
.qe-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  flex: 0 0 auto;
  border-radius: var(--pms-radius-md);
  color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
}
.qe-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.qe-title-row {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-4);
}
.qe-title {
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-semibold);
}
.qe-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: var(--pms-radius-pill);
  background: var(--pms-color-danger);
  color: var(--pms-color-text-inverse);
  font-size: var(--pms-font-size-12);
  line-height: 18px;
  font-weight: var(--pms-font-weight-semibold);
}
.qe-desc {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.qe-arrow {
  color: var(--pms-color-text-placeholder);
  flex: 0 0 auto;
}
</style>
