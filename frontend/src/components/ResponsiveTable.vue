<script setup>
import { computed, nextTick, onMounted, ref, useSlots, watch } from 'vue'
import { useBreakpoint } from '@/composables/useBreakpoint'
import EmptyState from '@/components/EmptyState.vue'

/**
 * 响应式表格：≥768 表格；<768 自动卡片（字段标签+值，操作按钮在卡片底部）。
 * 列配置 priority（high/medium/low）决定手机端卡片显示列；支持空态引导与行操作插槽。
 */
const props = defineProps({
  columns: { type: Array, required: true },
  data: { type: Array, default: () => [] },
  loading: { type: Boolean, default: false },
  rowKey: { type: [String, Function], default: 'id' },
  selectable: { type: Boolean, default: false },
  selection: { type: Array, default: () => [] },
  pagination: { type: Object, default: null },
  hideOnSinglePage: { type: Boolean, default: false },
  emptyText: { type: String, default: '暂无数据' },
  emptyHint: { type: String, default: '' },
  filtered: { type: Boolean, default: false },
  filterText: { type: String, default: '筛选无结果' },
  filterHint: { type: String, default: '当前筛选条件下没有找到数据，请调整筛选条件后重试。' },
  clearText: { type: String, default: '清除筛选' },
  loadingRows: { type: Number, default: 5 },
  actionsWidth: { type: [String, Number], default: 160 },
  actionsAlign: { type: String, default: 'right' },
  actionsColumn: { type: Boolean, default: true }
})
const emit = defineEmits(['update:selection', 'selection-change', 'page-change', 'clear-filters'])

const slots = useSlots()
const { isMobile } = useBreakpoint()
const tableRef = ref(null)
const selectedRows = ref([...(props.selection || [])])
let syncing = false

const PRIORITY_ALIAS = { 高: 'high', 中: 'medium', 低: 'low' }
function priorityOf(col) {
  const p = col?.priority
  return PRIORITY_ALIAS[p] || p || 'medium'
}
const mobileColumns = computed(() => props.columns.filter((c) => priorityOf(c) === 'high'))
const showActionsColumn = computed(() => props.actionsColumn && Boolean(slots.actions))

function rowKeyOf(row) {
  return typeof props.rowKey === 'function' ? props.rowKey(row) : row?.[props.rowKey]
}
const selectedKeySet = computed(() => new Set(selectedRows.value.map((r) => rowKeyOf(r))))

function slotName(col) {
  return col.slot || col.prop || col.key
}
function hasCustomSlot(col) {
  return Boolean(slots[slotName(col)])
}
function cellText(col, row) {
  if (col.formatter) return col.formatter(row, col)
  const value = row?.[col.prop]
  return value === null || value === undefined || value === '' ? '-' : value
}

function emitSelection(rows) {
  selectedRows.value = rows
  emit('update:selection', rows)
  emit('selection-change', rows)
}
function onDesktopSelection(rows) {
  if (syncing) return
  emitSelection(rows || [])
}
function syncTableSelection() {
  if (isMobile.value || !props.selectable || !tableRef.value) return
  syncing = true
  try {
    const keys = selectedKeySet.value
    for (const row of props.data) {
      tableRef.value.toggleRowSelection(row, keys.has(rowKeyOf(row)))
    }
  } finally {
    syncing = false
  }
}
function toggleMobile(row, checked) {
  const key = rowKeyOf(row)
  const next = selectedRows.value.filter((r) => rowKeyOf(r) !== key)
  if (checked) next.push(row)
  emitSelection(next)
}

watch(() => props.selection, (rows) => {
  selectedRows.value = [...(rows || [])]
  nextTick(syncTableSelection)
}, { deep: true })
watch(() => props.data, () => nextTick(syncTableSelection))
watch(isMobile, () => nextTick(syncTableSelection))
onMounted(() => nextTick(syncTableSelection))

const totalPages = computed(() => {
  const size = props.pagination?.pageSize || 1
  return Math.max(1, Math.ceil((props.pagination?.total || 0) / size))
})
const showPagination = computed(() => {
  if (!props.pagination || !(props.pagination.total > 0)) return false
  if (props.hideOnSinglePage && props.pagination.total <= props.pagination.pageSize) return false
  return true
})
function onCurrentChange(current) {
  emit('page-change', { page: current, pageSize: props.pagination.pageSize })
}
function onSizeChange(size) {
  emit('page-change', { page: 1, pageSize: size })
}
</script>

<template>
  <div class="rt">
    <template v-if="!isMobile">
      <el-table
        ref="tableRef"
        v-loading="loading && data.length > 0"
        :data="data"
        :row-key="rowKey"
        stripe
        :empty-text="emptyText"
        @selection-change="onDesktopSelection"
      >
        <el-table-column v-if="selectable" type="selection" width="48" reserve-selection />
        <el-table-column
          v-for="col in columns"
          :key="col.key || col.prop"
          :prop="col.prop"
          :label="col.label"
          :width="col.width"
          :min-width="col.minWidth"
          :align="col.align || 'left'"
          :show-overflow-tooltip="col.overflow !== false && !hasCustomSlot(col)"
          :fixed="col.fixed"
        >
          <template #default="scope">
            <slot
              v-if="hasCustomSlot(col)"
              :name="slotName(col)"
              :row="scope.row"
              :value="scope.row[col.prop]"
              :column="col"
            />
            <span v-else>{{ cellText(col, scope.row) }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="showActionsColumn" label="操作" :width="actionsWidth" :align="actionsAlign" fixed="right">
          <template #default="{ row }">
            <slot name="actions" :row="row" />
          </template>
        </el-table-column>
        <template #empty>
          <div v-if="loading" class="rt-skeleton" aria-label="加载中">
            <el-skeleton :rows="loadingRows" animated />
          </div>
          <div v-else class="rt-empty">
            <EmptyState
              :title="emptyText"
              :description="emptyHint"
              :filtered="filtered"
              :filter-text="filterText"
              :filter-hint="filterHint"
              :clear-text="clearText"
              :image-size="70"
              @clear="$emit('clear-filters')"
            >
              <slot name="empty-action" />
            </EmptyState>
          </div>
        </template>
      </el-table>
    </template>

    <template v-else>
      <div v-if="loading && !data.length" class="rt-cards" aria-label="加载中">
        <div v-for="i in loadingRows" :key="i" class="rt-card rt-skeleton-card">
          <el-skeleton :rows="2" animated />
        </div>
      </div>
      <div v-else v-loading="loading && data.length > 0" class="rt-cards">
        <div v-if="!loading && !data.length" class="rt-empty">
          <EmptyState
            :title="emptyText"
            :description="emptyHint"
            :filtered="filtered"
            :filter-text="filterText"
            :filter-hint="filterHint"
            :clear-text="clearText"
            :image-size="80"
            @clear="$emit('clear-filters')"
          >
            <slot name="empty-action" />
          </EmptyState>
        </div>
        <div v-for="row in data" :key="rowKeyOf(row)" class="rt-card">
          <div v-if="selectable" class="rt-card-head">
            <el-checkbox
              :model-value="selectedKeySet.has(rowKeyOf(row))"
              @change="(val) => toggleMobile(row, val)"
            />
            <span class="rt-card-title">#{{ rowKeyOf(row) }}</span>
          </div>
          <div v-if="!mobileColumns.length" class="rt-no-columns">未配置高优先级列</div>
          <div v-for="col in mobileColumns" :key="col.key || col.prop" class="rt-field">
            <span class="rt-label">{{ col.label }}</span>
            <div class="rt-value">
              <slot
                v-if="hasCustomSlot(col)"
                :name="slotName(col)"
                :row="row"
                :value="row[col.prop]"
                :column="col"
              />
              <span v-else>{{ cellText(col, row) }}</span>
            </div>
          </div>
          <div v-if="showActionsColumn" class="rt-card-actions">
            <slot name="actions" :row="row" />
          </div>
        </div>
      </div>
    </template>

    <div v-if="showPagination" class="rt-pagination">
      <template v-if="!isMobile">
        <el-pagination
          :current-page="pagination.page"
          :page-size="pagination.pageSize"
          :page-sizes="pagination.pageSizes || [10, 20, 50]"
          :total="pagination.total"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="onCurrentChange"
          @size-change="onSizeChange"
        />
      </template>
      <template v-else>
        <span class="rt-page-info">
          {{ pagination.page }} / {{ totalPages }} · 共 {{ pagination.total }} 条
        </span>
        <el-pagination
          :current-page="pagination.page"
          :page-size="pagination.pageSize"
          :total="pagination.total"
          layout="prev, next"
          @current-change="onCurrentChange"
        />
      </template>
    </div>
  </div>
</template>

<style scoped>
.rt {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-12);
  min-width: 0;
}
.rt-cards {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-12);
  min-height: 80px;
}
.rt-card {
  background: var(--pms-color-surface);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  box-shadow: var(--pms-shadow-sm);
  padding: var(--pms-spacing-12);
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-8);
}
.rt-card-head {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  padding-bottom: var(--pms-spacing-4);
  border-bottom: 1px dashed var(--pms-color-divider);
}
.rt-card-title {
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-semibold);
  color: var(--pms-color-text);
}
.rt-field {
  display: grid;
  grid-template-columns: 76px minmax(0, 1fr);
  align-items: start;
  gap: var(--pms-spacing-8);
  font-size: var(--pms-font-size-14);
}
.rt-label {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  line-height: 22px;
  white-space: nowrap;
}
.rt-value {
  min-width: 0;
  color: var(--pms-color-text);
  line-height: 22px;
  word-break: break-word;
  overflow-wrap: anywhere;
}
.rt-card-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: var(--pms-spacing-4);
  margin-top: var(--pms-spacing-4);
  padding-top: var(--pms-spacing-8);
  border-top: 1px solid var(--pms-color-divider);
}
.rt-no-columns {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.rt-empty {
  padding: var(--pms-spacing-16) 0;
}
.rt-skeleton {
  padding: var(--pms-spacing-12) var(--pms-spacing-16);
}
.rt-skeleton-card {
  min-height: 86px;
}
.rt-empty-hint {
  margin: var(--pms-spacing-4) 0 var(--pms-spacing-8);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  text-align: center;
}
.rt-pagination {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
}
.rt-page-info {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
@media (max-width: 767.98px) {
  .rt-pagination {
    justify-content: space-between;
    padding-top: var(--pms-spacing-4);
  }
  .rt-pagination :deep(.el-pagination) {
    padding: 0;
  }
  .rt-card-actions :deep(.el-button) {
    padding: 4px 6px;
  }
}
</style>
