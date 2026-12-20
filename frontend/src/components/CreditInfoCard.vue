<script setup>
import { computed } from 'vue'
import AppIcon from '@/components/AppIcon.vue'
import StatusBadge from '@/components/StatusBadge.vue'

/**
 * 信用信息卡：我的信用分 + 等级徽章 + 改进建议。
 * 分数只来自 /api/me/score（后端按登录人 principal 查询），不在任何页面提供查看他人分数的入口。
 */
const props = defineProps({
  score: { type: [Number, String], default: 0 },
  level: { type: String, default: '' },
  suggestion: { type: String, default: '' }
})

const scoreText = computed(() => {
  const n = Number(props.score)
  if (!Number.isFinite(n)) return '—'
  return Number.isInteger(n) ? String(n) : n.toFixed(1)
})
</script>

<template>
  <el-card shadow="never" class="credit-card">
    <div class="credit-top">
      <div class="credit-score-wrap">
        <div class="credit-label">我的信用分</div>
        <div class="credit-score">
          {{ scoreText }}<span class="credit-total">/ 100</span>
        </div>
      </div>
      <div class="credit-side">
        <StatusBadge v-if="level" module="CREDIT_LEVEL" :status="level" size="md" />
        <span class="credit-privacy">
          <AppIcon name="lock" :size="12" />
          仅本人可见
        </span>
      </div>
    </div>

    <div v-if="suggestion" class="credit-suggestion">
      <span class="cs-icon"><AppIcon name="bulb" :size="18" /></span>
      <div class="cs-body">
        <strong>改进建议</strong>
        <p>{{ suggestion }}</p>
      </div>
    </div>
  </el-card>
</template>

<style scoped>
.credit-card :deep(.el-card__body) {
  padding: var(--pms-spacing-20, 20px);
}
.credit-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pms-spacing-16);
  flex-wrap: wrap;
}
.credit-label {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-14);
}
.credit-score {
  margin-top: var(--pms-spacing-4);
  font-size: 40px;
  font-weight: var(--pms-font-weight-bold);
  line-height: 1.15;
  color: var(--pms-color-primary);
  font-variant-numeric: tabular-nums;
}
.credit-total {
  margin-left: 4px;
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
  color: var(--pms-color-text-muted);
}
.credit-side {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: var(--pms-spacing-8);
}
.credit-privacy {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.credit-suggestion {
  display: flex;
  align-items: flex-start;
  gap: var(--pms-spacing-8);
  margin-top: var(--pms-spacing-16);
  padding: var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-warning-soft);
  border: 1px solid var(--pms-color-warning-border);
  color: var(--pms-color-warning);
}
.cs-icon {
  flex: 0 0 auto;
  margin-top: 1px;
}
.cs-body {
  min-width: 0;
}
.cs-body strong {
  display: block;
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-semibold);
  margin-bottom: 2px;
}
.cs-body p {
  margin: 0;
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-12);
  line-height: var(--pms-line-height-base);
  word-break: break-word;
}

@media (max-width: 767.98px) {
  .credit-card :deep(.el-card__body) {
    padding: var(--pms-spacing-16);
  }
  .credit-score { font-size: var(--pms-font-size-24); }
  .credit-top { gap: var(--pms-spacing-12); }
}
</style>
