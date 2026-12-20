<script setup>
import { ElMessageBox } from 'element-plus'
import AppIcon from '@/components/AppIcon.vue'

/**
 * 行操作：图标 + tooltip；危险操作/带 confirm 的操作自动二次确认。
 * actions: [{ key, label, icon, type?, tooltip?, confirm?: string|boolean, disabled?, hidden?, loading? }]
 */
defineProps({
  actions: { type: Array, default: () => [] },
  row: { type: Object, default: () => ({}) }
})
const emit = defineEmits(['action'])

async function onClick(action, row) {
  if (action.disabled || action.hidden || action.loading) return
  if (action.confirm) {
    const message = typeof action.confirm === 'string'
      ? action.confirm
      : `确认执行「${action.label}」？`
    try {
      await ElMessageBox.confirm(message, '操作确认', {
        type: action.type === 'danger' ? 'warning' : 'info',
        confirmButtonText: action.confirmText || '确认',
        cancelButtonText: '取消'
      })
    } catch {
      return
    }
  }
  emit('action', action.key, row)
}
</script>

<template>
  <div class="list-actions">
    <template v-for="a in actions" :key="a.key">
      <el-tooltip v-if="!a.hidden" :content="a.tooltip || a.label" placement="top" :show-after="200">
        <el-button
          link
          :type="a.type || 'primary'"
          :disabled="a.disabled || a.loading"
          :loading="a.loading"
          :aria-label="a.label"
          class="list-action-btn"
          @click="onClick(a, row)"
        >
          <AppIcon :name="a.icon || 'settings'" :size="17" />
        </el-button>
      </el-tooltip>
    </template>
  </div>
</template>

<style scoped>
.list-actions {
  display: inline-flex;
  align-items: center;
  gap: var(--pms-spacing-4);
  flex-wrap: wrap;
}
.list-action-btn {
  padding: 4px 6px;
  min-width: 28px;
  height: 28px;
}
</style>
