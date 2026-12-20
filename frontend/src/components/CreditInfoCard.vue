<script setup>
import { computed } from 'vue'
import AppIcon from '@/components/AppIcon.vue'
import StatusBadge from '@/components/StatusBadge.vue'

/**
 * 信用摘要：只展示等级徽章 + 一句话建议。
 * 不展示具体分数、五维明细或权重；分数数据仍由 /api/me/score 仅供本人查询，不在界面渲染。
 */
const props = defineProps({
  level: { type: String, default: '' },
  suggestion: { type: String, default: '' }
})

const suggestionText = computed(() => {
  const text = String(props.suggestion || '').trim() || '继续保持，按时完成报修并及时评价，信用等级会稳步提升。'
  // 建议里不出现“权重”等评分细节，保持住户可理解的一句话
  return text.replace(/权重/g, '加分')
})
</script>

<template>
  <el-card shadow="never" class="credit-card">
    <div class="credit-head">
      <span class="credit-label">信用等级</span>
      <StatusBadge v-if="level" module="CREDIT_LEVEL" :status="level" size="md" />
      <span v-else class="credit-muted">暂无等级</span>
    </div>

    <div class="credit-suggestion">
      <span class="cs-icon" aria-hidden="true"><AppIcon name="bulb" :size="18" /></span>
      <p>{{ suggestionText }}</p>
    </div>
  </el-card>
</template>

<style scoped>
.credit-card :deep(.el-card__body) {
  padding: var(--pms-spacing-16);
}
.credit-head {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
.credit-label {
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
}
.credit-muted {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.credit-suggestion {
  display: flex;
  align-items: flex-start;
  gap: var(--pms-spacing-8);
  margin-top: var(--pms-spacing-12);
  padding: var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-warning-soft);
  border: 1px solid var(--pms-color-warning-border);
  color: var(--pms-color-text-secondary);
}
.cs-icon {
  flex: 0 0 auto;
  margin-top: 1px;
  color: var(--pms-color-warning);
}
.credit-suggestion p {
  margin: 0;
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-12);
  line-height: var(--pms-line-height-base);
  word-break: break-word;
}
</style>
