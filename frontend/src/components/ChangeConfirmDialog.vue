<script setup>
import { computed } from 'vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  title: { type: String, default: '确认修改' },
  changes: { type: Array, default: () => [] },
  loading: { type: Boolean, default: false },
  confirmText: { type: String, default: '确认修改' }
})
const emit = defineEmits(['update:modelValue', 'confirm'])

const visible = computed({
  get: () => props.modelValue,
  set: (value) => emit('update:modelValue', value)
})
</script>

<template>
  <ResponsiveSheet
    v-model="visible"
    :title="title"
    width="500px"
    drawer-size="68%"
  >
    <p class="change-hint">以下内容将按“原值 → 新值”修改，请确认：</p>
    <div class="change-list">
      <div v-for="change in changes" :key="change.label" class="change-row">
        <div class="change-label">{{ change.label }}</div>
        <div class="change-values">
          <span class="value-tag">原值</span>
          <span class="value-old">{{ change.from || '（空）' }}</span>
          <span class="change-arrow" aria-hidden="true">→</span>
          <span class="value-tag">新值</span>
          <span class="value-new">{{ change.to || '（空）' }}</span>
        </div>
      </div>
    </div>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="loading" @click="emit('confirm')">确认修改</el-button>
    </template>
  </ResponsiveSheet>
</template>

<style scoped>
.change-hint {
  margin: 0 0 var(--pms-spacing-12);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.change-list {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-10, 10px);
}
.change-row {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-4);
  padding: var(--pms-spacing-12);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
}
.change-label {
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
}
.change-values {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-4);
  flex-wrap: wrap;
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-12);
  line-height: 1.5;
  word-break: break-word;
}
.value-tag {
  color: var(--pms-color-text-muted);
}
.value-old {
  color: var(--pms-color-text-muted);
  text-decoration: line-through;
}
.value-new {
  color: var(--pms-color-primary);
  font-weight: var(--pms-font-weight-medium);
}
.change-arrow {
  color: var(--pms-color-primary);
  font-weight: var(--pms-font-weight-bold);
  flex: 0 0 auto;
}
</style>
