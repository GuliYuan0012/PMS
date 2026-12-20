<script setup>
import AppIcon from '@/components/AppIcon.vue'

/** 五维信用进度条：维度值 0~100，按分段使用语义色 */
const props = defineProps({
  dimensions: { type: Array, default: () => [] }
})

const DIM_ICONS = {
  rating: 'trophy',
  sample: 'list',
  completion: 'check',
  speed: 'clock',
  reputation: 'shield'
}

function clamp(value) {
  const n = Number(value)
  if (!Number.isFinite(n)) return 0
  return Math.max(0, Math.min(100, n))
}
function band(value) {
  const v = clamp(value)
  if (v >= 85) return 'high'
  if (v >= 60) return 'mid'
  return 'low'
}
function widthOf(value) {
  return `${clamp(value)}%`
}
function valueText(value) {
  const n = clamp(value)
  return Number.isInteger(n) ? String(n) : n.toFixed(1)
}
function iconOf(dim) {
  return DIM_ICONS[dim.key] || 'chart'
}
</script>

<template>
  <div class="dims">
    <div v-for="d in dimensions" :key="d.key" class="dim-row">
      <div class="dim-head">
        <span class="dim-name">
          <AppIcon :name="iconOf(d)" :size="16" />
          {{ d.label }}
        </span>
        <span class="dim-value" :class="`is-${band(d.value)}`">{{ valueText(d.value) }}</span>
      </div>
      <div class="dim-track">
        <div
          class="dim-fill"
          :class="`is-${band(d.value)}`"
          :style="{ width: widthOf(d.value) }"
          role="progressbar"
          :aria-label="d.label"
          aria-valuemin="0"
          aria-valuemax="100"
          :aria-valuenow="clamp(d.value)"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.dims {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
}
.dim-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  margin-bottom: var(--pms-spacing-8);
}
.dim-name {
  display: inline-flex;
  align-items: center;
  gap: var(--pms-spacing-4);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
}
.dim-name :deep(.app-icon) {
  color: var(--pms-color-text-muted);
}
.dim-value {
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-semibold);
  font-variant-numeric: tabular-nums;
}
.dim-value.is-high { color: var(--pms-color-success); }
.dim-value.is-mid { color: var(--pms-color-primary); }
.dim-value.is-low { color: var(--pms-color-warning); }
.dim-track {
  height: 10px;
  border-radius: var(--pms-radius-pill);
  background: var(--pms-color-surface-muted);
  overflow: hidden;
}
.dim-fill {
  height: 100%;
  border-radius: var(--pms-radius-pill);
  transition: width 0.6s ease;
  min-width: 2px;
}
.dim-fill.is-high { background: linear-gradient(90deg, var(--pms-color-success), #4ade80); }
.dim-fill.is-mid { background: linear-gradient(90deg, var(--pms-color-primary), #6b93ff); }
.dim-fill.is-low { background: linear-gradient(90deg, var(--pms-color-warning), #fbbf24); }
</style>
