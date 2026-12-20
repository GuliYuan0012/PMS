<script setup>
import { ref } from 'vue'
import { useBreakpoint } from '@/composables/useBreakpoint'

/**
 * 响应式筛选栏：≥768 内联展示（字段 + 查询/重置）；<768 折叠为「筛选」按钮，点击弹出抽屉。
 * 页面只监听 search / reset 事件；不改任何查询接口。
 */
const props = defineProps({
  activeCount: { type: Number, default: 0 },
  title: { type: String, default: '筛选' },
  resetText: { type: String, default: '重置' },
  searchText: { type: String, default: '查询' }
})
const emit = defineEmits(['search', 'reset'])
const { isMobile } = useBreakpoint()
const drawerOpen = ref(false)

function apply() {
  drawerOpen.value = false
  emit('search')
}
function reset() {
  drawerOpen.value = false
  emit('reset')
}
</script>

<template>
  <div class="rf">
    <!-- ≥768：内联筛选栏 -->
    <template v-if="!isMobile">
      <div class="rf-fields">
        <slot />
      </div>
      <div class="rf-actions">
        <el-button @click="emit('reset')">{{ resetText }}</el-button>
        <el-button type="primary" @click="emit('search')">{{ searchText }}</el-button>
      </div>
    </template>

    <!-- <768：折叠为抽屉 -->
    <template v-else>
      <div class="rf-mobile-bar">
        <el-button class="rf-trigger" @click="drawerOpen = true">
          筛选
          <span v-if="activeCount > 0" class="rf-count">{{ activeCount }}</span>
        </el-button>
        <el-button v-if="activeCount > 0" link type="primary" @click="emit('reset')">清空</el-button>
      </div>
      <el-drawer
        v-model="drawerOpen"
        direction="btt"
        size="72%"
        :title="title"
        class="rf-drawer"
      >
        <div class="rf-drawer-fields">
          <slot />
        </div>
        <template #footer>
          <div class="rf-drawer-footer">
            <el-button @click="reset">{{ resetText }}</el-button>
            <el-button type="primary" @click="apply">{{ searchText }}</el-button>
          </div>
        </template>
      </el-drawer>
    </template>
  </div>
</template>

<style scoped>
.rf {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
}
.rf-fields {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
  flex: 1 1 auto;
  min-width: 0;
}
.rf-fields :deep(.el-select),
.rf-fields :deep(.el-input) {
  width: 190px;
}
.rf-actions {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex: 0 0 auto;
}
.rf-mobile-bar {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
}
.rf-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  margin-left: var(--pms-spacing-4);
  border-radius: var(--pms-radius-pill);
  background: var(--pms-color-primary);
  color: var(--pms-color-text-inverse);
  font-size: var(--pms-font-size-12);
  line-height: 18px;
}
.rf-drawer-fields {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-12);
}
.rf-drawer-fields :deep(.el-select),
.rf-drawer-fields :deep(.el-input),
.rf-drawer-fields :deep(.el-date-editor) {
  width: 100%;
}
.rf-drawer-fields :deep(.el-form-item) {
  margin-bottom: 0;
}
.rf-drawer-footer {
  display: flex;
  gap: var(--pms-spacing-8);
}
.rf-drawer-footer :deep(.el-button) {
  flex: 1;
}
</style>
