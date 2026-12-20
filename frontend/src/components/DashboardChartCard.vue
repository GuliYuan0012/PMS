<script setup>
import AppIcon from '@/components/AppIcon.vue'

/** 图表卡片：标题/副标题 + 移动端图例折叠开关 */
defineProps({
  title: { type: String, required: true },
  subtitle: { type: String, default: '' },
  showLegendToggle: { type: Boolean, default: false },
  legendOpen: { type: Boolean, default: false }
})
defineEmits(['toggle-legend'])
</script>

<template>
  <el-card shadow="never" class="chart-card">
    <template #header>
      <div class="cc-head">
        <div class="cc-title-wrap">
          <span class="cc-title">{{ title }}</span>
          <span v-if="subtitle" class="cc-sub">{{ subtitle }}</span>
        </div>
        <el-button
          v-if="showLegendToggle"
          link
          type="primary"
          size="small"
          class="legend-toggle"
          :class="{ 'is-open': legendOpen }"
          @click="$emit('toggle-legend')"
        >
          图例
          <AppIcon name="chevron-down" :size="12" />
        </el-button>
      </div>
    </template>
    <slot />
  </el-card>
</template>

<style scoped>
.chart-card {
  height: 100%;
  border-radius: var(--pms-radius-lg);
}
.cc-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
}
.cc-title-wrap {
  display: flex;
  align-items: baseline;
  gap: var(--pms-spacing-8);
  min-width: 0;
  flex-wrap: wrap;
}
.cc-title {
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-semibold);
  color: var(--pms-color-text);
}
.cc-sub {
  font-size: var(--pms-font-size-12);
  color: var(--pms-color-text-muted);
}
.legend-toggle {
  flex: 0 0 auto;
  padding: 0 var(--pms-spacing-4);
}
.legend-toggle :deep(.app-icon) {
  transition: transform var(--pms-transition-fast);
  margin-left: 2px;
}
.legend-toggle.is-open :deep(.app-icon) {
  transform: rotate(180deg);
}
</style>
