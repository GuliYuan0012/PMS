<script setup>
import AppIcon from '@/components/AppIcon.vue'

/** 顶部指标卡：数值 + 环比百分比 + 趋势箭头（上涨/下降/持平） */
defineProps({
  title: { type: String, required: true },
  value: { type: [String, Number], required: true },
  suffix: { type: String, default: '' },
  sub: { type: String, default: '' },
  icon: { type: String, default: 'chart' },
  change: { type: Number, default: null },
  direction: { type: String, default: 'flat' },
  tone: { type: String, default: 'neutral' },
  trendLabel: { type: String, default: '环比' }
})
</script>

<template>
  <el-card shadow="never" class="metric-card">
    <div class="mc-top">
      <span class="mc-title">{{ title }}</span>
      <span class="mc-icon"><AppIcon :name="icon" :size="18" /></span>
    </div>
    <div class="mc-value">
      {{ value }}<span v-if="suffix" class="mc-suffix">{{ suffix }}</span>
    </div>
    <div class="mc-bottom">
      <span class="mc-sub">{{ sub }}</span>
      <span class="mc-trend" :class="`is-${tone}`">
        <AppIcon
          :name="direction === 'up' ? 'trend-up' : direction === 'down' ? 'trend-down' : 'trend-flat'"
          :size="14"
        />
        <span class="mc-change">
          {{ change === null || change === undefined ? '—' : `${change > 0 ? '+' : ''}${change.toFixed(1)}%` }}
        </span>
        <span class="mc-trend-label">{{ trendLabel }}</span>
      </span>
    </div>
  </el-card>
</template>

<style scoped>
.metric-card {
  height: 100%;
  border-radius: var(--pms-radius-lg);
}
.metric-card :deep(.el-card__body) {
  padding: var(--pms-spacing-16);
}
.mc-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
}
.mc-title {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-14);
}
.mc-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: var(--pms-radius-md);
  color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
  flex: 0 0 auto;
}
.mc-value {
  margin-top: var(--pms-spacing-8);
  font-size: var(--pms-font-size-24);
  font-weight: var(--pms-font-weight-bold);
  line-height: 1.25;
  color: var(--pms-color-text);
  font-variant-numeric: tabular-nums;
  word-break: break-all;
}
.mc-suffix {
  margin-left: 3px;
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
  color: var(--pms-color-text-muted);
}
.mc-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
  margin-top: var(--pms-spacing-8);
}
.mc-sub {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  min-width: 0;
}
.mc-trend {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: var(--pms-font-size-12);
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
.mc-trend.is-positive { color: var(--pms-color-success); }
.mc-trend.is-negative { color: var(--pms-color-danger); }
.mc-trend.is-neutral { color: var(--pms-color-text-muted); }
.mc-change { font-weight: var(--pms-font-weight-semibold); }
.mc-trend-label { color: var(--pms-color-text-muted); margin-left: 2px; }

@media (max-width: 767.98px) {
  .metric-card :deep(.el-card__body) { padding: var(--pms-spacing-12); }
  .mc-value { font-size: var(--pms-font-size-20); }
  .mc-title { font-size: var(--pms-font-size-12); }
  .mc-icon { width: 28px; height: 28px; }
}
</style>
