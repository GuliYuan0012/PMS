<script setup>
import AppIcon from '@/components/AppIcon.vue'
</script>

<template>
  <div class="pc-only-notice" role="status">
    <AppIcon name="monitor" :size="20" class="notice-icon" />
    <div class="notice-body">
      <strong>建议 PC 操作</strong>
      <span>
        当前管理页在手机端为只读模式，新增 / 编辑 / 删除 / 导入等写操作已禁用。
        工单管理、费用管理、访客审核可直接在手机端处理。
      </span>
    </div>
  </div>
</template>

<style scoped>
.pc-only-notice {
  display: flex;
  align-items: flex-start;
  gap: var(--pms-spacing-8);
  padding: var(--pms-spacing-12);
  margin-bottom: var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-warning-soft);
  border: 1px solid var(--pms-color-warning-border);
  color: var(--pms-color-warning);
}
.notice-icon {
  flex: 0 0 auto;
  margin-top: 1px;
}
.notice-body {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.notice-body strong {
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-semibold);
}
.notice-body span {
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-12);
  line-height: var(--pms-line-height-base);
}
</style>
