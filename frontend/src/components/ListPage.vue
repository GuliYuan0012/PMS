<script setup>
import { computed } from 'vue'
import { useSlots } from 'vue'
import ResponsiveFilter from '@/components/ResponsiveFilter.vue'
import ResponsiveTable from '@/components/ResponsiveTable.vue'
import AppIcon from '@/components/AppIcon.vue'

/**
 * 公共列表页布局：统一页头/导出位置、筛选栏（手机抽屉）、表格/卡片、分页、批量区、空态引导。
 * 页面只需传列配置与数据，列插槽/行操作/筛选/批量通过插槽注入；不涉及接口。
 */
const props = defineProps({
  title: { type: String, required: true },
  subtitle: { type: String, default: '' },
  columns: { type: Array, required: true },
  data: { type: Array, default: () => [] },
  loading: { type: Boolean, default: false },
  pagination: { type: Object, default: null },
  hideOnSinglePage: { type: Boolean, default: false },
  emptyText: { type: String, default: '暂无数据' },
  emptyHint: { type: String, default: '' },
  filtered: { type: Boolean, default: false },
  filterText: { type: String, default: '筛选无结果' },
  filterHint: { type: String, default: '当前筛选条件下没有找到数据，请调整筛选条件后重试。' },
  clearText: { type: String, default: '清除筛选' },
  loadingRows: { type: Number, default: 5 },
  rowKey: { type: [String, Function], default: 'id' },
  selectable: { type: Boolean, default: false },
  selection: { type: Array, default: () => [] },
  actionsWidth: { type: [String, Number], default: 150 },
  activeFilterCount: { type: Number, default: 0 },
  showExport: { type: Boolean, default: false },
  exportLabel: { type: String, default: '导出' },
  exporting: { type: Boolean, default: false }
})
const emit = defineEmits(['search', 'reset', 'page-change', 'update:selection', 'export', 'clear-filters'])

const slots = useSlots()
const RESERVED = new Set(['filters', 'header-actions', 'batch', 'row-actions', 'empty-action'])
const cellSlots = computed(() => Object.keys(slots).filter((name) => !RESERVED.has(name)))

const selectionModel = computed({
  get: () => props.selection,
  set: (rows) => emit('update:selection', rows)
})
</script>

<template>
  <div class="list-page">
    <div class="lp-head">
      <div class="lp-heading">
        <h2 class="page-title">{{ title }}</h2>
        <p v-if="subtitle" class="page-subtitle">{{ subtitle }}</p>
      </div>
      <div class="lp-head-actions">
        <slot name="header-actions" />
        <!-- 导出按钮统一固定在页头最右侧 -->
        <el-button
          v-if="showExport"
          type="success"
          :loading="exporting"
          class="lp-export-btn"
          @click="$emit('export')"
        >
          <AppIcon name="download" :size="16" />
          <span class="lp-export-text">{{ exportLabel }}</span>
        </el-button>
      </div>
    </div>

    <ResponsiveFilter
      v-if="$slots.filters"
      :active-count="activeFilterCount"
      @search="$emit('search')"
      @reset="$emit('reset')"
    >
      <slot name="filters" />
    </ResponsiveFilter>

    <div v-if="$slots.batch" class="lp-batch">
      <slot name="batch" />
    </div>

    <ResponsiveTable
      v-model:selection="selectionModel"
      :columns="columns"
      :data="data"
      :loading="loading"
      :row-key="rowKey"
      :selectable="selectable"
      :pagination="pagination"
      :hide-on-single-page="hideOnSinglePage"
      :empty-text="emptyText"
      :empty-hint="emptyHint"
      :filtered="filtered"
      :filter-text="filterText"
      :filter-hint="filterHint"
      :clear-text="clearText"
      :loading-rows="loadingRows"
      :actions-width="actionsWidth"
      :actions-column="Boolean($slots['row-actions'])"
      @page-change="$emit('page-change', $event)"
      @clear-filters="$emit('clear-filters')"
    >
      <template #actions="slotProps">
        <slot name="row-actions" v-bind="slotProps" />
      </template>
      <template #empty-action>
        <slot name="empty-action" />
      </template>
      <template v-for="name in cellSlots" :key="name" #[name]="slotProps">
        <slot :name="name" v-bind="slotProps" />
      </template>
    </ResponsiveTable>
  </div>
</template>

<style scoped>
.list-page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
}
.lp-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pms-spacing-12);
  flex-wrap: wrap;
}
.lp-heading { min-width: 0; }
.lp-heading .page-subtitle { margin-bottom: 0; }
.lp-head-actions {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
  flex: 0 0 auto;
}
.lp-batch {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
}
@media (max-width: 575.98px) {
  .lp-head { gap: var(--pms-spacing-8); }
  .lp-head-actions { width: 100%; justify-content: flex-end; }
  .lp-export-text { display: none; }
}
</style>
