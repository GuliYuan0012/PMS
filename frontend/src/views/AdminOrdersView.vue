<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { adminOrderList, approveOrder, rejectOrder } from '@/api/admin'
import { ORDER_CATEGORY, ORDER_URGENCY, label } from '@/utils/labels'
import { formatDateTime, formatMoney } from '@/utils/format'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import { useAuthStore } from '@/stores/auth'
import request from '@/api/request'
import ResponsiveTable from '@/components/ResponsiveTable.vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import AppIcon from '@/components/AppIcon.vue'

const route = useRoute()
const auth = useAuthStore()

const STATUS_TABS = [
  { name: 'pending', label: '待派单' },
  { name: 'processing', label: '处理中' },
  { name: 'completed', label: '已完成' },
  { name: 'all', label: '全部' }
]

const PROCESSING = ['ASSIGNED', 'ACCEPTED', 'IN_PROGRESS', 'WAITING_PARTS', 'NO_ACCESS', 'PENDING_ACCEPT']
const COMPLETED = ['COMPLETED', 'CLOSED', 'CANCELED', 'MERGED']
const TAB_STATUSES = {
  pending: ['PENDING'],
  processing: PROCESSING,
  completed: COMPLETED,
  all: ['PENDING', ...PROCESSING, ...COMPLETED]
}

const SORT_OPTIONS = [
  { value: 'latest', label: '最新优先' },
  { value: 'oldest', label: '最早优先' }
]

function tabFromQuery(status) {
  const value = String(status || '').toUpperCase()
  if (!value || value === 'PENDING') return 'pending'
  if (PROCESSING.includes(value)) return 'processing'
  if (COMPLETED.includes(value)) return 'completed'
  return 'pending'
}

const activeTab = ref(tabFromQuery(route.query.status))
const sortOrder = ref('latest')

const loading = ref(false)
const rows = ref([])
const page = ref(1)
const pageSize = ref(10)
const selection = ref([])

const houses = ref([])
const users = ref([])

const columns = [
  { prop: 'id', label: '工单号', width: 90, priority: 'high', formatter: (row) => `#${row.id}` },
  { prop: 'category', label: '报修类型', width: 110, priority: 'high', slot: 'category' },
  { prop: 'houseId', label: '房间', minWidth: 150, priority: 'high', slot: 'room' },
  { prop: 'creatorId', label: '报修人', width: 110, priority: 'high', slot: 'reporter' },
  { prop: 'status', label: '状态', width: 100, priority: 'high', slot: 'status' },
  {
    prop: 'createdAt',
    label: '提交时间',
    width: 170,
    priority: 'high',
    formatter: (row) => formatDateTime(row.createdAt)
  }
]

const emptyText = computed(() => ({
  pending: '暂无待派单工单',
  processing: '暂无处理中工单',
  completed: '暂无已完成工单',
  all: '暂无工单'
}[activeTab.value] || '暂无工单'))
const emptyHint = '可切换状态 tab 查看其他工单'

const houseMap = computed(() => Object.fromEntries(houses.value.map((house) => [Number(house.id), house])))
const userMap = computed(() => Object.fromEntries(users.value.map((user) => [Number(user.id), user])))

const STAFF_ROLE_LABEL = { MANAGER: '物业经理', FINANCE: '收费员', WORKER: '维修工' }

const workerOptions = computed(() => {
  const staff = users.value
    .filter((user) => user.userType === 'STAFF' && user.status === 'ACTIVE')
    .map((user) => ({
      id: Number(user.id),
      name: user.realName || `员工 #${user.id}`,
      role: user.staffRole || '',
      self: false
    }))
  if (staff.length) return staff
  // 员工没有 user:read 权限时无法拉取员工列表，至少保留“指派给自己”
  if (auth.role === 'STAFF' && auth.user?.id) {
    return [{
      id: Number(auth.user.id),
      name: auth.user.realName || '当前员工',
      role: auth.user.staffRole || '',
      self: true
    }]
  }
  return []
})

const sortedRows = computed(() => {
  const asc = activeTab.value === 'all' && sortOrder.value === 'oldest'
  return [...rows.value].sort((a, b) => {
    const timeA = String(a.createdAt || '')
    const timeB = String(b.createdAt || '')
    const byTime = timeA.localeCompare(timeB)
    if (byTime !== 0) return asc ? byTime : -byTime
    return asc ? Number(a.id) - Number(b.id) : Number(b.id) - Number(a.id)
  })
})

const total = computed(() => sortedRows.value.length)
const pagedRows = computed(() => {
  const start = (page.value - 1) * pageSize.value
  return sortedRows.value.slice(start, start + pageSize.value)
})

function houseName(row) {
  const house = houseMap.value[Number(row.houseId)]
  if (!house) return row.houseId ? `房间 #${row.houseId}` : '—'
  return `${house.building_no || ''}栋${house.unit_no || ''}单元${house.room_no || ''}` || `房间 #${house.id}`
}

function reporterName(row) {
  const user = userMap.value[Number(row.creatorId)]
  if (user?.realName) return user.realName
  return row.creatorId ? `住户 #${row.creatorId}` : '—'
}

function assigneeName(row) {
  if (!row.assigneeId) return '未派单'
  const user = userMap.value[Number(row.assigneeId)]
  return user?.realName || `员工 #${row.assigneeId}`
}

function workerLabel(worker) {
  const role = worker.role ? `（${STAFF_ROLE_LABEL[worker.role] || worker.role}）` : ''
  return `${worker.name}${role}${worker.self ? '（我）' : ''}`
}

async function fetchPaged(url, params = {}) {
  const all = []
  let current = 1
  let totalCount = 0
  while (current <= 50) {
    const data = await request.get(url, {
      params: { ...params, page: current, pageSize: 50 },
      silentError: true
    })
    const part = data.list || []
    all.push(...part)
    totalCount = Number(data.total || all.length)
    if (all.length >= totalCount || !part.length) break
    current += 1
  }
  return all
}

async function fetchStatusRows(status) {
  const all = []
  let current = 1
  let totalCount = 0
  while (current <= 50) {
    const data = await adminOrderList({ page: current, pageSize: 50, status })
    const part = data.list || []
    all.push(...part)
    totalCount = Number(data.total || all.length)
    if (all.length >= totalCount || !part.length) break
    current += 1
  }
  return all
}

async function loadHouses() {
  try {
    houses.value = await fetchPaged('/admin/houses')
  } catch {
    houses.value = []
  }
}

async function loadUsers() {
  // 员工无 user:read；管理员可拉取用户列表（报修人姓名、维修工选项）
  if (auth.role !== 'ADMIN') return
  try {
    users.value = await fetchPaged('/admin/users')
  } catch {
    users.value = []
  }
}

async function loadRows() {
  loading.value = true
  try {
    const statuses = TAB_STATUSES[activeTab.value] || []
    const groups = await Promise.all(statuses.map((status) => fetchStatusRows(status)))
    rows.value = [...new Map(groups.flat().map((row) => [row.id, row])).values()]
    const pages = Math.max(1, Math.ceil(rows.value.length / pageSize.value))
    if (page.value > pages) page.value = 1
  } finally {
    loading.value = false
  }
}

async function onTabChange() {
  page.value = 1
  selection.value = []
  await loadRows()
}

function clearFilters() {
  activeTab.value = 'all'
  page.value = 1
  selection.value = []
  loadRows()
}

function onSortChange() {
  page.value = 1
  selection.value = []
}

function onPageChange({ page: nextPage, pageSize: nextSize }) {
  page.value = nextPage
  if (nextSize && nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
  }
  selection.value = []
}

// ---------------- 行内派单 ----------------
const dispatchDialog = ref(false)
const dispatchTargets = ref([])
const dispatchWorkerId = ref(null)
const dispatchBatchMode = ref(false)
const dispatching = ref(false)
const dispatchProgress = ref({ done: 0, total: 0 })

const dispatchTitle = computed(() =>
  dispatchBatchMode.value ? `批量派单（${dispatchTargets.value.length} 条）` : '派单给维修工')
const dispatchTargetLabel = computed(() => {
  if (!dispatchTargets.value.length) return ''
  if (dispatchBatchMode.value) return `已选择 ${dispatchTargets.value.length} 条待派单工单`
  return `工单 #${dispatchTargets.value[0].id}`
})

function openDispatch(targets, batch = false) {
  if (!targets.length) return
  dispatchTargets.value = targets
  dispatchBatchMode.value = batch
  dispatchWorkerId.value = workerOptions.value.length ? workerOptions.value[0].id : null
  dispatchDialog.value = true
}

function openRowDispatch(row) {
  openDispatch([row], false)
}

function openBatchDispatch() {
  const pendingRows = selection.value.filter((row) => row.status === 'PENDING')
  if (!pendingRows.length) {
    ElMessage.warning('请先选择待派单工单')
    return
  }
  openDispatch(pendingRows, true)
}

async function confirmDispatch() {
  if (!dispatchWorkerId.value) {
    ElMessage.warning('请选择维修工')
    return
  }
  if (dispatching.value) return
  dispatching.value = true
  const targets = [...dispatchTargets.value]
  let ok = 0
  let fail = 0
  dispatchProgress.value = { done: 0, total: targets.length }
  try {
    for (const row of targets) {
      try {
        await approveOrder(row.id, Number(dispatchWorkerId.value))
        ok += 1
      } catch {
        fail += 1
      } finally {
        dispatchProgress.value = { ...dispatchProgress.value, done: dispatchProgress.value.done + 1 }
      }
    }
    if (!ok) return
    if (fail) ElMessage.warning(`派单完成：成功 ${ok} 条，失败 ${fail} 条`)
    else ElMessage.success(targets.length > 1 ? `已派单 ${ok} 条工单` : '已派单')
    dispatchDialog.value = false
    selection.value = []
    await loadRows()
  } finally {
    dispatching.value = false
  }
}

// ---------------- 驳回 ----------------
const rejectDialog = ref(false)
const rejectTargets = ref([])
const rejectReason = ref('')
const rejectBatchMode = ref(false)
const rejecting = ref(false)
const rejectProgress = ref({ done: 0, total: 0 })

const rejectTitle = computed(() =>
  rejectBatchMode.value ? `批量驳回（${rejectTargets.value.length} 条）` : '驳回工单')
const rejectTargetLabel = computed(() => {
  if (!rejectTargets.value.length) return ''
  if (rejectBatchMode.value) return `已选择 ${rejectTargets.value.length} 条待派单工单`
  return `工单 #${rejectTargets.value[0].id}`
})

function openReject(targets, batch = false) {
  if (!targets.length) return
  rejectTargets.value = targets
  rejectBatchMode.value = batch
  rejectReason.value = ''
  rejectDialog.value = true
}

function openRowReject(row) {
  openReject([row], false)
}

function openBatchReject() {
  const pendingRows = selection.value.filter((row) => row.status === 'PENDING')
  if (!pendingRows.length) {
    ElMessage.warning('请先选择待派单工单')
    return
  }
  openReject(pendingRows, true)
}

async function confirmReject() {
  if (!rejectReason.value.trim()) {
    ElMessage.warning('请填写驳回原因，住户会看到这条说明')
    return
  }
  if (rejecting.value) return
  rejecting.value = true
  const targets = [...rejectTargets.value]
  const reason = rejectReason.value.trim()
  let ok = 0
  let fail = 0
  rejectProgress.value = { done: 0, total: targets.length }
  try {
    for (const row of targets) {
      try {
        await rejectOrder(row.id, reason)
        ok += 1
      } catch {
        fail += 1
      } finally {
        rejectProgress.value = { ...rejectProgress.value, done: rejectProgress.value.done + 1 }
      }
    }
    if (!ok) return
    if (fail) ElMessage.warning(`驳回完成：成功 ${ok} 条，失败 ${fail} 条`)
    else ElMessage.success(targets.length > 1 ? `已驳回 ${ok} 条工单` : '已驳回')
    rejectDialog.value = false
    selection.value = []
    await loadRows()
  } finally {
    rejecting.value = false
  }
}

function handleMoreBatch(command) {
  if (command === 'reject') openBatchReject()
}

// ---------------- 查看详情 ----------------
const detailDialog = ref(false)
const detailRow = ref(null)

function openDetail(row) {
  detailRow.value = row
  detailDialog.value = true
}

onMounted(async () => {
  await Promise.allSettled([loadHouses(), loadUsers()])
  await loadRows()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">工单管理</h2>
      <p class="page-subtitle">审核住户报修并派单给维修工</p>
    </div>

    <el-tabs v-model="activeTab" class="status-tabs" @tab-change="onTabChange">
      <el-tab-pane
        v-for="tab in STATUS_TABS"
        :key="tab.name"
        :label="tab.label"
        :name="tab.name"
      />
    </el-tabs>

    <div class="table-toolbar">
      <div class="batch-bar">
        <span class="batch-count">已选 {{ selection.length }} 项</span>
        <el-button type="primary" :disabled="!selection.length" @click="openBatchDispatch">批量派单</el-button>
        <el-dropdown trigger="click" :disabled="!selection.length" @command="handleMoreBatch">
          <el-button :disabled="!selection.length">
            更多<AppIcon name="chevron-down" :size="14" />
          </el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="reject">批量驳回</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>

      <!-- 默认时间倒序；排序能力只在「全部」tab 展开 -->
      <div v-if="activeTab === 'all'" class="sort-control">
        <span class="sort-label">排序</span>
        <el-select v-model="sortOrder" style="width: 130px" @change="onSortChange">
          <el-option
            v-for="option in SORT_OPTIONS"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </div>
    </div>

    <ResponsiveTable
      v-model:selection="selection"
      :columns="columns"
      :data="pagedRows"
      :loading="loading"
      selectable
      row-key="id"
      :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
      :hide-on-single-page="true"
      :empty-text="emptyText"
      :empty-hint="emptyHint"
      :filtered="activeTab !== 'all'"
      @clear-filters="clearFilters"
      :actions-width="160"
      @page-change="onPageChange"
    >
      <template #category="{ row }">{{ label(ORDER_CATEGORY, row.category) }}</template>
      <template #room="{ row }">{{ houseName(row) }}</template>
      <template #reporter="{ row }">{{ reporterName(row) }}</template>
      <template #status="{ row }">
        <StatusBadge module="REPAIR_ORDER" :status="row.status" size="sm" />
      </template>
      <template #actions="{ row }">
        <div class="row-actions">
          <el-button v-if="row.status === 'PENDING'" link type="primary" @click="openRowDispatch(row)">派单</el-button>
          <el-button v-if="row.status === 'PENDING'" link type="danger" @click="openRowReject(row)">驳回</el-button>
          <el-button link type="primary" @click="openDetail(row)">查看</el-button>
        </div>
      </template>
    </ResponsiveTable>

    <!-- 行内派单小窗 -->
    <ResponsiveSheet v-model="dispatchDialog" :title="dispatchTitle" width="420px" drawer-size="64%">
      <div v-if="dispatchTargetLabel" class="dialog-target">{{ dispatchTargetLabel }}</div>
      <div v-if="dispatching" class="batch-progress">
        <div class="batch-progress__label">批量派单进度 {{ dispatchProgress.done }} / {{ dispatchProgress.total }}</div>
        <el-progress :percentage="dispatchProgress.total ? Math.round((dispatchProgress.done / dispatchProgress.total) * 100) : 0" :show-text="false" :stroke-width="6" />
      </div>
      <el-form label-position="top">
        <el-form-item label="维修工" required>
          <el-select
            v-model="dispatchWorkerId"
            placeholder="请选择维修工"
            style="width: 100%"
            :disabled="!workerOptions.length"
          >
            <el-option
              v-for="worker in workerOptions"
              :key="worker.id"
              :label="workerLabel(worker)"
              :value="worker.id"
            />
          </el-select>
          <p v-if="!workerOptions.length" class="dialog-hint">暂无可选维修工，请稍后重试或联系管理员。</p>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dispatchDialog = false">取消</el-button>
        <el-button
          type="primary"
          :loading="dispatching"
          :disabled="!workerOptions.length"
          @click="confirmDispatch"
        >确认派单</el-button>
      </template>
    </ResponsiveSheet>

    <!-- 驳回弹窗：理由必填 -->
    <ResponsiveSheet v-model="rejectDialog" :title="rejectTitle" width="440px" drawer-size="66%">
      <div v-if="rejectTargetLabel" class="dialog-target">{{ rejectTargetLabel }}</div>
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
        :title="rejectBatchMode ? DANGER_CONFIRM.batchRejectOrders(rejectTargets.length) : DANGER_CONFIRM.rejectOrder(rejectTargets[0]?.id)"
      />
      <div v-if="rejecting" class="batch-progress">
        <div class="batch-progress__label">批量驳回进度 {{ rejectProgress.done }} / {{ rejectProgress.total }}</div>
        <el-progress :percentage="rejectProgress.total ? Math.round((rejectProgress.done / rejectProgress.total) * 100) : 0" :show-text="false" :stroke-width="6" />
      </div>
      <el-form label-position="top">
        <el-form-item label="驳回理由" required>
          <el-input
            v-model="rejectReason"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="请填写驳回原因，住户会看到这条说明"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rejectDialog = false">取消</el-button>
        <el-button type="danger" :loading="rejecting" @click="confirmReject">确认驳回</el-button>
      </template>
    </ResponsiveSheet>

    <!-- 全量详情 -->
    <ResponsiveSheet
      v-model="detailDialog"
      :title="detailRow ? `工单详情 #${detailRow.id}` : '工单详情'"
      width="520px"
      drawer-size="78%"
    >
      <template v-if="detailRow">
        <div class="detail-desc">
          <div class="detail-label">问题描述</div>
          <p>{{ detailRow.description || '—' }}</p>
        </div>
        <dl class="detail-list">
          <div><dt>报修类型</dt><dd>{{ label(ORDER_CATEGORY, detailRow.category) }}</dd></div>
          <div><dt>房间</dt><dd>{{ houseName(detailRow) }}</dd></div>
          <div><dt>报修人</dt><dd>{{ reporterName(detailRow) }}</dd></div>
          <div><dt>紧急程度</dt><dd>{{ label(ORDER_URGENCY, detailRow.urgency) }}</dd></div>
          <div>
            <dt>状态</dt>
            <dd><StatusBadge module="REPAIR_ORDER" :status="detailRow.status" size="sm" /></dd>
          </div>
          <div><dt>提交时间</dt><dd>{{ formatDateTime(detailRow.createdAt) }}</dd></div>
          <div><dt>维修工</dt><dd>{{ assigneeName(detailRow) }}</dd></div>
          <div><dt>卖家等级</dt><dd>{{ detailRow.sellerLevel || '—' }}</dd></div>
          <div><dt>材料费</dt><dd>{{ formatMoney(detailRow.materialFeeFen) }}</dd></div>
        </dl>
      </template>
      <template #footer>
        <el-button @click="detailDialog = false">关闭</el-button>
      </template>
    </ResponsiveSheet>
  </div>
</template>

<style scoped>
.batch-progress { margin: 0 0 var(--pms-spacing-12); padding: var(--pms-spacing-8) var(--pms-spacing-12); background: var(--pms-color-surface-muted); border-radius: var(--pms-radius-md); }
.batch-progress__label { margin-bottom: var(--pms-spacing-4); color: var(--pms-color-text-secondary); font-size: var(--pms-font-size-12); }
.page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 1180px;
  margin: 0 auto;
}
.status-tabs {
  margin-bottom: calc(-1 * var(--pms-spacing-8));
}
.status-tabs :deep(.el-tabs__header) {
  margin-bottom: var(--pms-spacing-8);
}
.table-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-12);
  flex-wrap: wrap;
}
.batch-bar {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
.batch-count {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  white-space: nowrap;
}
.sort-control {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  margin-left: auto;
}
.sort-label {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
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
}
.dialog-hint {
  margin: var(--pms-spacing-4) 0 0;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.detail-desc {
  margin-bottom: var(--pms-spacing-16);
  padding: var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
}
.detail-label {
  margin-bottom: var(--pms-spacing-4);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.detail-desc p {
  margin: 0;
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  line-height: 1.6;
  word-break: break-word;
  white-space: pre-wrap;
}
.detail-list {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: var(--pms-spacing-12) var(--pms-spacing-16);
  margin: 0;
}
.detail-list > div {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-4);
  min-width: 0;
}
.detail-list dt {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.detail-list dd {
  margin: 0;
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  word-break: break-word;
}

@media (max-width: 767.98px) {
  .page { max-width: none; }
  .sort-control { margin-left: 0; }
  .detail-list { grid-template-columns: 1fr; }
}
</style>
