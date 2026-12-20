<script setup>
import { useBreakpoint } from '@/composables/useBreakpoint'
import AppIcon from '@/components/AppIcon.vue'

/**
 * 响应式批量操作：≥768 直接展示操作按钮；<768 收起为「更多」下拉菜单。
 * actions: [{ key, label, type?, plain?, disabled?, loading? }]
 */
const props = defineProps({
  actions: { type: Array, default: () => [] },
  selectedCount: { type: Number, default: 0 }
})
const emit = defineEmits(['action'])
const { isMobile } = useBreakpoint()

function run(key) {
  if (!props.selectedCount) return
  const action = props.actions.find((item) => item.key === key)
  if (action?.loading) return
  emit('action', key)
}
</script>

<template>
  <div class="rba">
    <span class="rba-count">已选 {{ selectedCount }} 项</span>
    <!-- ≥768：按钮平铺 -->
    <template v-if="!isMobile">
      <el-button
        v-for="a in actions"
        :key="a.key"
        :type="a.type || 'default'"
        :plain="a.plain"
        :disabled="!selectedCount || a.disabled || a.loading"
        :loading="a.loading"
        @click="run(a.key)"
      >
        {{ a.label }}
      </el-button>
    </template>
    <!-- <768：批量操作收进「更多」 -->
    <el-dropdown v-else trigger="click" :disabled="!selectedCount" @command="run">
      <el-button :disabled="!selectedCount">
        更多
        <AppIcon name="chevron-down" :size="14" />
      </el-button>
      <template #dropdown>
        <el-dropdown-menu>
          <el-dropdown-item
            v-for="a in actions"
            :key="a.key"
            :command="a.key"
            :disabled="!selectedCount || a.disabled || a.loading"
          >
            {{ a.label }}
          </el-dropdown-item>
        </el-dropdown-menu>
      </template>
    </el-dropdown>
  </div>
</template>

<style scoped>
.rba {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
}
.rba-count {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  white-space: nowrap;
}
</style>
