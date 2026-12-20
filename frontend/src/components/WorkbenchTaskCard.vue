<script setup>
import AppIcon from '@/components/AppIcon.vue'

defineProps({
  task: { type: Object, required: true }
})
const emit = defineEmits(['open'])
</script>

<template>
  <button
    type="button"
    class="task-card"
    :class="`task-card--${task.tone || 'primary'}`"
    :aria-label="`${task.title}：${task.value}${task.unit || ''}，${task.action}`"
    @click="emit('open', task)"
  >
    <span class="task-card__icon" aria-hidden="true">
      <AppIcon :name="task.icon || 'clipboard'" :size="22" />
    </span>
    <span class="task-card__main">
      <span class="task-card__title">{{ task.title }}</span>
      <span class="task-card__value">
        {{ task.value }}<small v-if="task.unit">{{ task.unit }}</small>
      </span>
      <span v-if="task.desc" class="task-card__desc">{{ task.desc }}</span>
    </span>
    <span class="task-card__action">
      {{ task.action }}<AppIcon name="chevron-right" :size="14" />
    </span>
  </button>
</template>

<style scoped>
.task-card {
  width: 100%;
  display: flex;
  align-items: flex-start;
  gap: var(--pms-spacing-12);
  padding: var(--pms-spacing-16);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
  box-shadow: var(--pms-shadow-sm);
  text-align: left;
  cursor: pointer;
  transition: transform var(--pms-transition-fast), box-shadow var(--pms-transition-fast), border-color var(--pms-transition-fast);
}
.task-card:hover {
  transform: translateY(-1px);
  border-color: var(--pms-color-primary-border);
  box-shadow: var(--pms-shadow-md);
}
.task-card__icon {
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
.task-card--success .task-card__icon {
  color: var(--pms-color-success);
  background: var(--pms-color-success-soft);
}
.task-card--warning .task-card__icon {
  color: var(--pms-color-warning);
  background: var(--pms-color-warning-soft);
}
.task-card--danger .task-card__icon {
  color: var(--pms-color-danger);
  background: var(--pms-color-danger-soft);
}
.task-card__main {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.task-card__title {
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
}
.task-card__value {
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-24);
  font-weight: var(--pms-font-weight-bold);
  line-height: 1.15;
}
.task-card__value small {
  margin-left: 3px;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  font-weight: var(--pms-font-weight-regular);
}
.task-card__desc {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  line-height: 1.5;
}
.task-card__action {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  flex: 0 0 auto;
  margin-top: 2px;
  color: var(--pms-color-primary);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
  white-space: nowrap;
}
</style>
