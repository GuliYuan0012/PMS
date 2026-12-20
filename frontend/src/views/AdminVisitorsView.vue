<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { adminVisitors, approveVisitor, rejectVisitor } from '@/api/visitor'
import { formatDateTime } from '@/utils/format'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import ResponsiveTable from '@/components/ResponsiveTable.vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import StatusBadge from '@/components/StatusBadge.vue'

const STATUS_TABS = [
  { name: 'pending', label: '待审核' },
  { name: 'history', label: '历史' }
]
const TAB_STATUSES = {
  pending: ['REGISTERED'],
  history: ['APPROVED', 'ENTERED', 'REJECTED', 'EXPIRED']
}

const activeTab = ref('pending')
const loading = ref(false)
const rows = ref([])
const page = ref(1)
const pageSize = ref(10)

const columns = [
  { prop: 'visitor_name', label: '访客', width: 110, priority: 'high' },
  { prop: 'visitor_phone', label: '手机号', width: 130, priority: 'high' },
  { prop: 'house', label: '被访房屋', minWidth: 140, priority: 'high', slot: 'house' },
  { prop: 'owner_name', label: '业主', width: 110, priority: 'medium' },
  { prop: 'visit_at', label: '来访时间', width: 170, priority: 'high', formatter: (row) => formatDateTime(row.visit_at) },
  { prop: 'status', label: '状态', width: 100, priority: 'high', slot: 'status' }
]

const total = computed(() => rows.value.length)
const pagedRows = computed(() => {
  const start = (page.value - 1) * pageSize.value
  return rows.value.slice(start, start + pageSize.value)
})
const emptyText = computed(() => (activeTab.value === 'pending' ? '暂无待审核访客' : '暂无历史访客'))

async function fetchStatus(status) {
  const all = []
  let current = 1
  let totalCount = 0
  while (current <= 50) {
    const data = await adminVisitors({ page: current, pageSize: 50, status })
    const part = data.list || []
    all.push(...part)
    totalCount = Number(data.total || all.length)
    if (all.length >= totalCount || !part.length) break
    current += 1
  }
  return all
}

async function load() {
  loading.value = true
  try {
    const groups = await Promise.all(TAB_STATUSES[activeTab.value].map((status) => fetchStatus(status)))
    rows.value = [...new Map(groups.flat().map((row) => [row.id, row])).values()]
      .sort((a, b) => Number(b.id) - Number(a.id))
    const pages = Math.max(1, Math.ceil(rows.value.length / pageSize.value))
    if (page.value > pages) page.value = pages
  } finally {
    loading.value = false
  }
}

function onTabChange() {
  page.value = 1
  load()
}

function clearFilters() {
  activeTab.value = 'pending'
  page.value = 1
  load()
}

function onPageChange({ page: nextPage, pageSize: nextSize }) {
  page.value = nextPage
  if (nextSize && nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
  }
}

function houseText(row) {
  return `${row.building_no || ''} ${row.room_no || ''}`.trim() || `房屋 #${row.house_id}`
}

// ---------------- 通过 / 拒绝 ----------------
const actingId = ref(null)

async function approve(row) {
  if (actingId.value) return
  actingId.value = row.id
  try {
    await approveVisitor(row.id)
    rows.value = rows.value.filter((item) => item.id !== row.id)
    const pages = Math.max(1, Math.ceil(rows.value.length / pageSize.value))
    if (page.value > pages) page.value = pages
    ElMessage.success('已通过')
  } catch {
    // 拦截器已提示
  } finally {
    actingId.value = null
  }
}

const rejectDialog = ref(false)
const rejectTarget = ref(null)
const rejectReason = ref('')
const rejecting = ref(false)

function openReject(row) {
  rejectTarget.value = row
  rejectReason.value = ''
  rejectDialog.value = true
}

async function submitReject() {
  if (!rejectReason.value.trim()) {
    ElMessage.warning('请填写拒绝原因')
    return
  }
  if (rejecting.value || !rejectTarget.value) return
  rejecting.value = true
  try {
    await rejectVisitor(rejectTarget.value.id, rejectReason.value.trim())
    const rejectedId = rejectTarget.value.id
    rows.value = rows.value.filter((item) => item.id !== rejectedId)
    const pages = Math.max(1, Math.ceil(rows.value.length / pageSize.value))
    if (page.value > pages) page.value = pages
    ElMessage.success('已拒绝')
    rejectDialog.value = false
  } catch {
    // 拦截器已提示
  } finally {
    rejecting.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">访客审核</h2>
      <p class="page-subtitle">只处理待审核预约；已审核记录在历史中查看</p>
    </div>

    <el-tabs v-model="activeTab" class="visitor-tabs" @tab-change="onTabChange">
      <el-tab-pane
        v-for="tab in STATUS_TABS"
        :key="tab.name"
        :label="tab.label"
        :name="tab.name"
      />
    </el-tabs>

    <ResponsiveTable
      :columns="columns"
      :data="pagedRows"
      :loading="loading"
      row-key="id"
      :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
      :hide-on-single-page="true"
      :empty-text="emptyText"
      :empty-hint="activeTab === 'pending' ? '暂无待审核访客，已审核记录可在历史中查看' : '已审核的访客预约会出现在这里'"
      :filtered="activeTab !== 'pending'"
      @clear-filters="clearFilters"
      :actions-width="100"
      :actions-column="activeTab === 'pending'"
      @page-change="onPageChange"
    >
      <template #house="{ row }">{{ houseText(row) }}</template>
      <template #status="{ row }">
        <StatusBadge module="VISITOR" :status="row.status" size="sm" />
      </template>
      <template #actions="{ row }">
        <div class="row-actions">
          <el-button link type="success" :loading="actingId === row.id" @click="approve(row)">通过</el-button>
          <el-button link type="danger" @click="openReject(row)">拒绝</el-button>
        </div>
      </template>
    </ResponsiveTable>

    <!-- 拒绝弹窗：原因必填 -->
    <ResponsiveSheet v-model="rejectDialog" title="拒绝访客预约" width="420px" drawer-size="60%">
      <div v-if="rejectTarget" class="dialog-target">
        {{ rejectTarget.visitor_name }} · {{ houseText(rejectTarget) }} · {{ formatDateTime(rejectTarget.visit_at) }}
      </div>
      <el-alert
        v-if="rejectTarget"
        type="warning"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
        :title="DANGER_CONFIRM.rejectVisitor(rejectTarget.visitor_name)"
      />
      <el-form label-position="top">
        <el-form-item label="拒绝原因" required>
          <el-input
            v-model="rejectReason"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="请填写拒绝原因"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rejectDialog = false">取消</el-button>
        <el-button type="danger" :loading="rejecting" @click="submitReject">确认拒绝</el-button>
      </template>
    </ResponsiveSheet>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 1180px;
  margin: 0 auto;
}
.visitor-tabs {
  margin-bottom: calc(-1 * var(--pms-spacing-8));
}
.visitor-tabs :deep(.el-tabs__header) {
  margin-bottom: var(--pms-spacing-8);
}
.row-actions {
  display: inline-flex;
  align-items: center;
  gap: var(--pms-spacing-4);
  flex-wrap: wrap;
}
.row-actions :deep(.el-button) {
  padding: 0;
  height: auto;
}
.dialog-target {
  margin-bottom: var(--pms-spacing-12);
  padding: var(--pms-spacing-8) var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-12);
  line-height: 1.5;
  word-break: break-word;
}
@media (max-width: 767.98px) {
  .page { max-width: none; }
}
</style>
