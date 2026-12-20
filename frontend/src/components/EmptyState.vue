<script setup>
import { computed } from 'vue'

/**
 * 通用列表空态：
 * - filtered=false：无数据，展示页面自定义引导/主按钮（或默认插槽）；
 * - filtered=true：筛选无结果，展示「清除筛选」按钮并触发 clear。
 */
const props = defineProps({
  title: { type: String, default: '暂无数据' },
  description: { type: String, default: '' },
  filtered: { type: Boolean, default: false },
  filterText: { type: String, default: '筛选无结果' },
  filterHint: { type: String, default: '当前筛选条件下没有找到数据，请调整筛选条件后重试。' },
  clearText: { type: String, default: '清除筛选' },
  actionText: { type: String, default: '' },
  actionLoading: { type: Boolean, default: false },
  imageSize: { type: Number, default: 76 }
})
const emit = defineEmits(['action', 'clear'])

const heading = computed(() => (props.filtered ? props.filterText : props.title))
const hint = computed(() => (props.filtered ? props.filterHint : props.description))
</script>

<template>
  <div class="empty-state" :class="{ 'is-filtered': filtered }">
    <el-empty :description="heading" :image-size="imageSize">
      <p v-if="hint" class="empty-state__hint">{{ hint }}</p>
      <el-button
        v-if="filtered"
        type="primary"
        plain
        class="empty-state__clear"
        @click="emit('clear')"
      >{{ clearText }}</el-button>
      <el-button
        v-else-if="actionText"
        type="primary"
        :loading="actionLoading"
        class="empty-state__action"
        @click="emit('action')"
      >{{ actionText }}</el-button>
      <slot v-else />
    </el-empty>
  </div>
</template>

<style scoped>
.empty-state {
  padding: var(--pms-spacing-16) 0;
}
.empty-state__hint {
  margin: var(--pms-spacing-4) 0 var(--pms-spacing-12);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  line-height: 1.6;
  text-align: center;
}
.empty-state.is-filtered .empty-state__hint {
  color: var(--pms-color-text-muted);
}
.empty-state :deep(.el-empty__description) {
  margin-bottom: var(--pms-spacing-8);
}
</style>
