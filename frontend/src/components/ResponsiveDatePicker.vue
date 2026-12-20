<script setup>
import { computed } from 'vue'
import { useBreakpoint } from '@/composables/useBreakpoint'
import AppIcon from '@/components/AppIcon.vue'

/**
 * 响应式日期选择：PC 使用 el-date-picker；<768 使用原生日期控件（调起系统移动端日期/时间选择器）。
 * 支持 type: date | datetime | month。
 */
const props = defineProps({
  modelValue: { type: [String, Date, Number], default: '' },
  type: { type: String, default: 'date' },
  valueFormat: { type: String, default: 'YYYY-MM-DD' },
  placeholder: { type: String, default: '请选择日期' },
  disabledDate: { type: Function, default: null },
  minDate: { type: [String, Date], default: null },
  disabled: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue'])
const { isMobile } = useBreakpoint()

const nativeType = computed(() =>
  props.type === 'datetime' ? 'datetime-local' : props.type === 'month' ? 'month' : 'date')

const pad = (n) => String(n).padStart(2, '0')
const fmtDate = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
const fmtDateTime = (d) => `${fmtDate(d)}T${pad(d.getHours())}:${pad(d.getMinutes())}`
const fmtMonth = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}`

function toNativeValue(value) {
  if (!value) return ''
  const s = String(value)
  if (props.type === 'datetime') return s.length >= 16 ? s.slice(0, 16) : s
  if (props.type === 'date') return s.slice(0, 10)
  if (props.type === 'month') return s.slice(0, 7)
  return s
}
const nativeValue = computed(() => toNativeValue(props.modelValue))

const minValue = computed(() => {
  if (!props.minDate) return undefined
  const d = props.minDate instanceof Date ? props.minDate : new Date(props.minDate)
  if (Number.isNaN(d.getTime())) return undefined
  if (props.type === 'datetime') return fmtDateTime(d)
  if (props.type === 'month') return fmtMonth(d)
  return fmtDate(d)
})

function onNativeInput(event) {
  let v = event.target.value
  if (!v) {
    emit('update:modelValue', '')
    return
  }
  if (props.type === 'datetime' && v.length === 16) v = `${v}:00`
  emit('update:modelValue', v)
}
function onDesktopInput(value) {
  emit('update:modelValue', value ?? '')
}
</script>

<template>
  <el-date-picker
    v-if="!isMobile"
    :model-value="modelValue"
    :type="type"
    :value-format="valueFormat"
    :placeholder="placeholder"
    :disabled-date="disabledDate"
    :disabled="disabled"
    class="rdp-desktop"
    style="width: 100%"
    @update:model-value="onDesktopInput"
  />
  <label v-else class="rdp-mobile" :class="{ 'is-disabled': disabled }">
    <AppIcon name="calendar" :size="16" class="rdp-icon" />
    <input
      class="rdp-native"
      :type="nativeType"
      :value="nativeValue"
      :min="minValue"
      :placeholder="placeholder"
      :disabled="disabled"
      :aria-label="placeholder"
      @input="onNativeInput"
    />
  </label>
</template>

<style scoped>
.rdp-mobile {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  width: 100%;
  min-height: 36px;
  padding: 0 var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  border: 1px solid var(--pms-color-border);
  background: var(--pms-color-surface);
  box-sizing: border-box;
  transition: border-color var(--pms-transition-fast), box-shadow var(--pms-transition-fast);
}
.rdp-mobile:focus-within {
  border-color: var(--pms-color-primary);
  box-shadow: var(--pms-shadow-focus);
}
.rdp-mobile.is-disabled {
  opacity: 0.6;
}
.rdp-icon {
  color: var(--pms-color-text-muted);
  flex: 0 0 auto;
}
.rdp-native {
  flex: 1;
  min-width: 0;
  height: 34px;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--pms-color-text);
  font: inherit;
  color-scheme: light;
}
</style>
