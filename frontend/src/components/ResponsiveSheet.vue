<script setup>
import { computed } from 'vue'
import { useBreakpoint } from '@/composables/useBreakpoint'

/**
 * 响应式弹窗：PC 端居中 el-dialog；<768 自动切换为底部抽屉（el-drawer，direction=btt）。
 * footer 插槽在移动端固定在抽屉底部，适合表单提交按钮。
 */
const props = defineProps({
  modelValue: { type: Boolean, default: false },
  title: { type: String, default: '' },
  width: { type: [String, Number], default: '480px' },
  drawerSize: { type: [String, Number], default: '86%' },
  closeOnClickModal: { type: Boolean, default: true }
})
const emit = defineEmits(['update:modelValue'])
const { isMobile } = useBreakpoint()

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})
</script>

<template>
  <el-drawer
    v-if="isMobile"
    v-model="visible"
    direction="btt"
    :size="drawerSize"
    :title="title"
    :close-on-click-modal="closeOnClickModal"
    class="responsive-sheet"
  >
    <div class="pms-sheet-body">
      <slot />
    </div>
    <template v-if="$slots.footer" #footer>
      <div class="pms-sheet-footer">
        <slot name="footer" />
      </div>
    </template>
  </el-drawer>

  <el-dialog
    v-else
    v-model="visible"
    :title="title"
    :width="width"
    :close-on-click-modal="closeOnClickModal"
    class="responsive-dialog"
  >
    <slot />
    <template v-if="$slots.footer" #footer>
      <slot name="footer" />
    </template>
  </el-dialog>
</template>

<style scoped>
.pms-sheet-body {
  padding-bottom: var(--pms-spacing-8);
}
.pms-sheet-footer {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  width: 100%;
}
.pms-sheet-footer :deep(.el-button) {
  flex: 1;
  margin-left: 0;
}
</style>

<style>
/* 底部抽屉内部滚动与底部提交栏（全局唯一类名） */
.responsive-sheet .el-drawer__body {
  padding: var(--pms-spacing-16);
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
}
.responsive-sheet .el-drawer__footer {
  padding: var(--pms-spacing-12) var(--pms-spacing-16) calc(var(--pms-spacing-12) + env(safe-area-inset-bottom));
  border-top: 1px solid var(--pms-color-divider);
}
</style>
