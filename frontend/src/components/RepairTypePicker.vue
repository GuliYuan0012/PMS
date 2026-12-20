<script setup>
import AppIcon from '@/components/AppIcon.vue'
import { ORDER_CATEGORY } from '@/utils/labels'

defineProps({
  modelValue: { type: String, default: '' }
})
const emit = defineEmits(['update:modelValue'])

const TYPES = [
  { value: 'WATER', icon: 'droplet', hint: '水管 / 漏水' },
  { value: 'ELECTRIC', icon: 'bolt', hint: '电路 / 灯具' },
  { value: 'ELEVATOR', icon: 'elevator', hint: '电梯故障' },
  { value: 'DOOR', icon: 'door', hint: '门窗损坏' },
  { value: 'PUBLIC', icon: 'building', hint: '公共区域' },
  { value: 'OTHER', icon: 'dots', hint: '其他问题' }
]

function select(value) {
  emit('update:modelValue', value)
}
</script>

<template>
  <div class="type-picker" role="radiogroup" aria-label="报修类型">
    <button
      v-for="type in TYPES"
      :key="type.value"
      type="button"
      role="radio"
      :aria-checked="modelValue === type.value"
      class="type-option"
      :class="{ 'is-active': modelValue === type.value }"
      @click="select(type.value)"
    >
      <span class="type-option__icon" aria-hidden="true">
        <AppIcon :name="type.icon" :size="30" />
      </span>
      <span class="type-option__label">{{ ORDER_CATEGORY[type.value] }}</span>
      <span class="type-option__hint">{{ type.hint }}</span>
    </button>
  </div>
</template>

<style scoped>
.type-picker {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--pms-spacing-12);
  width: 100%;
}
.type-option {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  min-height: 100px;
  padding: var(--pms-spacing-12) var(--pms-spacing-8);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
  color: var(--pms-color-text);
  cursor: pointer;
  transition: border-color var(--pms-transition-fast), background var(--pms-transition-fast), box-shadow var(--pms-transition-fast);
}
.type-option:hover {
  border-color: var(--pms-color-primary-border);
  background: var(--pms-color-primary-soft);
}
.type-option:focus-visible {
  outline: 2px solid var(--pms-color-primary);
  outline-offset: 2px;
}
.type-option.is-active {
  border-color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
  box-shadow: 0 0 0 1px var(--pms-color-primary);
}
.type-option__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: 50%;
  color: var(--pms-color-text-secondary);
  background: var(--pms-color-surface-muted);
}
.type-option.is-active .type-option__icon {
  color: var(--pms-color-primary);
  background: var(--pms-color-surface);
}
.type-option__label {
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
}
.type-option__hint {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  line-height: 1.3;
  text-align: center;
}

@media (max-width: 767.98px) {
  .type-picker {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
