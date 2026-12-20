<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listRepairOrders, reviewableOrders, reviewedOrders, cancelRepairOrder, createReview } from '@/api/repair'
import { orderDisplayStatus, orderStatusGroup } from '@/config/statusMap'
import { repairTypeOf } from '@/config/repairTypes'
import { formatDateTime } from '@/utils/format'
import { useSubmitGuard } from '@/composables/useSubmitGuard'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import AppIcon from '@/components/AppIcon.vue'
import EmptyState from '@/components/EmptyState.vue'

const route = useRoute()
const router = useRouter()
const loading = ref(false)
const list = ref([])
const statusTab = ref('all')

const STATUS_TABS = [
  { name: 'all', label: '全部' },
  { name: 'processing', label: '处理中' },
  { name: 'completed', label: '已完成' }
]

const pageTitle = computed(() => (route.path === '/orders' ? '工单列表' : '我的报修'))
const pageSubtitle = computed(() => (route.path === '/orders' ? '查看报修处理进度' : '提交报修并跟踪处理进度'))

const filteredList = computed(() => {
  if (statusTab.value === 'all') return list.value
  return list.value.filter((row) => orderStatusGroup(row) === statusTab.value)
})

const filteredEmpty = computed(() => statusTab.value !== 'all' && list.value.length > 0)

function clearFilters() {
  statusTab.value = 'all'
}

const emptyText = computed(() => {
  if (statusTab.value === 'processing') return '暂无处理中的报修'
  if (statusTab.value === 'completed') return '暂无已完成的报修'
  return '暂无报修'
})

// 进度弹层
const progressDialog = ref(false)
const progressOrder = ref(null)
const canceling = ref(false)
const PROGRESS_STEPS = ['已提交', '已派单', '维修中', '已完成']

function isProcessing(row) {
  return orderStatusGroup(row) === 'processing'
}

function canReview(row) {
  return row?.status === 'COMPLETED' && !row.reviewed
}

function openProgress(row) {
  progressOrder.value = row
  progressDialog.value = true
}

function progressStep(order) {
  const status = order?.status
  if (status === 'PENDING') return 0
  if (status === 'ASSIGNED') return 1
  if (status === 'COMPLETED' || status === 'CLOSED') return 3
  return 2
}

const progressCurrentStep = computed(() => progressStep(progressOrder.value))

function stepClass(index) {
  if (index < progressCurrentStep.value) return 'is-done'
  if (index === progressCurrentStep.value) return 'is-current'
  return ''
}

const progressHint = computed(() => {
  const status = progressOrder.value?.status
  if (status === 'PENDING') return '已收到你的报修，等待物业派单'
  if (status === 'ASSIGNED') return '物业已安排维修人员，请保持电话畅通'
  if (status === 'ACCEPTED') return '维修人员已接单，即将上门'
  if (status === 'IN_PROGRESS') return '维修人员正在处理'
  if (status === 'WAITING_PARTS') return '正在等待维修配件'
  if (status === 'NO_ACCESS') return '暂时无法入户，物业会再联系你'
  if (status === 'PENDING_ACCEPT') return '维修已完成，等待你验收'
  if (status === 'COMPLETED' || status === 'CLOSED') return '本次报修已处理完成'
  return ''
})

async function load() {
  loading.value = true
  try {
    const data = await listRepairOrders({ page: 1, pageSize: 50 })
    let reviewables = []
    let reviewed = []
    try {
      reviewables = await reviewableOrders()
    } catch {
      reviewables = []
    }
    try {
      reviewed = await reviewedOrders()
    } catch {
      reviewed = []
    }
    const activeList = data.list || []
    const activeIds = new Set(activeList.map((o) => o.id))
    const reviewableIds = new Set((reviewables || []).map((o) => o.id))
    // 在办工单 + 已完成待评价 + 已完成已评价合并展示；状态文案统一走住户端映射
    list.value = [
      ...activeList,
      ...(reviewables || []).filter((o) => !activeIds.has(o.id)),
      ...(reviewed || [])
        .filter((o) => !activeIds.has(o.id) && !reviewableIds.has(o.id))
        .map((o) => ({ ...o, reviewed: true }))
    ]
  } finally {
    loading.value = false
  }
}

function goCreate() {
  router.push('/my/repairs/new')
}

function cardTime(row) {
  const text = formatDateTime(row?.createdAt)
  return text === '—' ? text : text.slice(0, 16)
}

// 评价
const reviewDialog = ref(false)
const reviewTarget = ref(null)
const reviewForm = reactive({ rating: 5, content: '' })

function openReview(row) {
  reviewTarget.value = row
  reviewForm.rating = 5
  reviewForm.content = ''
  reviewDialog.value = true
}

const { submitting: reviewSubmitting, run: runReview } = useSubmitGuard(async () => {
  if (!reviewTarget.value) return
  if (!reviewForm.rating) {
    ElMessage.warning('请选择评分')
    return
  }
  await createReview(reviewTarget.value.id, {
    rating: reviewForm.rating,
    content: reviewForm.content.trim() || undefined
  })
  ElMessage.success('评价已提交')
  reviewDialog.value = false
  load()
})

function submitReview() {
  return runReview()
}

function reviewFromProgress() {
  const target = progressOrder.value
  progressDialog.value = false
  if (target) openReview(target)
}

async function cancelFromProgress() {
  if (!progressOrder.value) return
  try {
    await ElMessageBox.confirm('确认撤销这条报修？', '撤销确认')
  } catch {
    return
  }
  canceling.value = true
  try {
    await cancelRepairOrder(progressOrder.value.id)
    ElMessage.success('已撤销')
    progressDialog.value = false
    await load()
  } finally {
    canceling.value = false
  }
}

onMounted(async () => {
  await load()
  if (route.query.new === '1') router.replace('/my/repairs/new')
  const progressId = Number(route.query.progressId)
  if (Number.isFinite(progressId) && progressId > 0) {
    const target = list.value.find((order) => Number(order.id) === progressId)
    if (target) openProgress(target)
  }
})
</script>

<template>
  <div class="page">
    <div class="page-head page-head--row">
      <div>
        <h2 class="page-title">{{ pageTitle }}</h2>
        <p class="page-subtitle">{{ pageSubtitle }}</p>
      </div>
      <el-button type="primary" @click="goCreate">新建报修</el-button>
    </div>

    <el-tabs v-model="statusTab" class="status-tabs">
      <el-tab-pane
        v-for="tab in STATUS_TABS"
        :key="tab.name"
        :label="tab.label"
        :name="tab.name"
      />
    </el-tabs>

    <div v-loading="loading" class="repair-list-wrap">
      <div v-if="!loading && !filteredList.length" class="repair-empty">
        <EmptyState
          :title="emptyText"
          description="遇到设施损坏或生活问题，可以提交报修，我们会尽快安排处理。"
          :filtered="filteredEmpty"
          action-text="去报修"
          :image-size="76"
          @action="goCreate"
          @clear="clearFilters"
        />
      </div>
      <div v-else class="repair-grid">
        <article v-for="row in filteredList" :key="row.id" class="repair-card">
          <div class="repair-card__top">
            <span
              class="repair-card__icon"
              :title="repairTypeOf(row.category).label"
              :aria-label="repairTypeOf(row.category).label"
            >
              <AppIcon :name="repairTypeOf(row.category).icon" :size="24" />
            </span>
            <div class="repair-card__main">
              <p class="repair-card__desc">{{ row.description }}</p>
              <div class="repair-card__meta">
                <StatusBadge
                  module="REPAIR_ORDER"
                  :status="orderDisplayStatus(row)"
                  audience="resident"
                  size="sm"
                />
                <time class="repair-card__time">{{ cardTime(row) }}</time>
              </div>
            </div>
          </div>
          <div v-if="isProcessing(row) || canReview(row)" class="repair-card__actions">
            <el-button v-if="isProcessing(row)" type="primary" link @click="openProgress(row)">
              查看进度<AppIcon name="chevron-right" :size="14" />
            </el-button>
            <el-button v-if="canReview(row)" type="primary" link @click="openReview(row)">去评价</el-button>
          </div>
        </article>
      </div>
    </div>

    <!-- 进度：手机底部抽屉 / PC 居中弹窗 -->
    <ResponsiveSheet v-model="progressDialog" title="报修进度" width="460px" drawer-size="72%">
      <template v-if="progressOrder">
        <div class="progress-summary">
          <span class="progress-summary__icon" aria-hidden="true">
            <AppIcon :name="repairTypeOf(progressOrder.category).icon" :size="22" />
          </span>
          <div class="progress-summary__main">
            <p class="progress-summary__desc">{{ progressOrder.description }}</p>
            <div class="progress-summary__meta">
              <StatusBadge
                module="REPAIR_ORDER"
                :status="orderDisplayStatus(progressOrder)"
                audience="resident"
                size="sm"
              />
              <span class="repair-card__time">{{ cardTime(progressOrder) }}</span>
            </div>
          </div>
        </div>

        <ol class="progress-steps" aria-label="报修处理进度">
          <li
            v-for="(step, index) in PROGRESS_STEPS"
            :key="step"
            class="progress-step"
            :class="stepClass(index)"
          >
            <span class="progress-step__dot" aria-hidden="true" />
            <span class="progress-step__label">{{ step }}</span>
          </li>
        </ol>
        <p class="progress-hint">{{ progressHint }}</p>
      </template>
      <template #footer>
        <el-button
          v-if="progressOrder?.status === 'PENDING'"
          type="danger"
          plain
          :loading="canceling"
          @click="cancelFromProgress"
        >撤销报修</el-button>
        <el-button
          v-if="canReview(progressOrder)"
          type="primary"
          @click="reviewFromProgress"
        >去评价</el-button>
        <el-button @click="progressDialog = false">关闭</el-button>
      </template>
    </ResponsiveSheet>

    <!-- 评价：手机底部抽屉 / PC 居中弹窗 -->
    <ResponsiveSheet v-model="reviewDialog" title="评价工单" width="480px" drawer-size="78%">
      <el-form label-position="top" class="full-form">
        <el-form-item label="服务评分">
          <el-rate v-model="reviewForm.rating" :max="5" size="large" show-score score-template="{value} 分" />
        </el-form-item>
        <el-form-item label="评价内容">
          <el-input
            v-model="reviewForm.content"
            type="textarea"
            :rows="4"
            maxlength="200"
            show-word-limit
            placeholder="说说本次维修服务体验（选填，最多 200 字）"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="reviewDialog = false">取消</el-button>
        <el-button type="primary" :loading="reviewSubmitting" @click="submitReview">提交评价</el-button>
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
  max-width: 980px;
  margin: 0 auto;
}
.page-head--row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pms-spacing-12);
}
.status-tabs {
  margin-bottom: calc(-1 * var(--pms-spacing-8));
}
.status-tabs :deep(.el-tabs__header) {
  margin-bottom: var(--pms-spacing-8);
}
.repair-list-wrap {
  min-height: 160px;
}
.repair-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: var(--pms-spacing-12);
}
.repair-card {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-8);
  padding: var(--pms-spacing-16);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
  box-shadow: var(--pms-shadow-sm);
}
.repair-card__top {
  display: flex;
  align-items: flex-start;
  gap: var(--pms-spacing-12);
  min-width: 0;
}
.repair-card__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  flex: 0 0 auto;
  border-radius: 50%;
  color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
}
.repair-card__main {
  display: flex;
  flex: 1;
  min-width: 0;
  flex-direction: column;
  gap: var(--pms-spacing-8);
}
.repair-card__desc {
  margin: 0;
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  line-height: 1.5;
  word-break: break-word;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.repair-card__meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
.repair-card__time {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  white-space: nowrap;
}
.repair-card__actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: var(--pms-spacing-8);
  min-height: 24px;
}
.repair-card__actions :deep(.el-button) {
  padding: 0;
  height: auto;
}
.repair-empty {
  padding: var(--pms-spacing-16) 0;
}
.progress-summary {
  display: flex;
  align-items: flex-start;
  gap: var(--pms-spacing-12);
  padding: var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
}
.progress-summary__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  flex: 0 0 auto;
  border-radius: 50%;
  color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
}
.progress-summary__main {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-8);
}
.progress-summary__desc {
  margin: 0;
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  line-height: 1.5;
  word-break: break-word;
}
.progress-summary__meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
.progress-steps {
  display: flex;
  justify-content: space-between;
  gap: var(--pms-spacing-4);
  margin: var(--pms-spacing-24) 0 var(--pms-spacing-12);
  padding: 0;
  list-style: none;
}
.progress-step {
  position: relative;
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: center;
  gap: var(--pms-spacing-8);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  text-align: center;
}
.progress-step::before {
  content: '';
  position: absolute;
  top: 6px;
  left: -50%;
  width: 100%;
  height: 2px;
  background: var(--pms-color-border);
}
.progress-step:first-child::before {
  display: none;
}
.progress-step__dot {
  position: relative;
  z-index: 1;
  width: 14px;
  height: 14px;
  border: 2px solid var(--pms-color-border);
  border-radius: 50%;
  background: var(--pms-color-surface);
}
.progress-step.is-done,
.progress-step.is-current {
  color: var(--pms-color-text-secondary);
}
.progress-step.is-done::before,
.progress-step.is-current::before {
  background: var(--pms-color-primary);
}
.progress-step.is-done .progress-step__dot {
  border-color: var(--pms-color-primary);
  background: var(--pms-color-primary);
}
.progress-step.is-current .progress-step__dot {
  border-color: var(--pms-color-primary);
  box-shadow: 0 0 0 3px var(--pms-color-primary-soft);
}
.progress-step.is-current {
  color: var(--pms-color-primary);
  font-weight: var(--pms-font-weight-medium);
}
.progress-hint {
  margin: 0;
  padding: var(--pms-spacing-8) var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-primary-soft);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  line-height: 1.5;
}
.full-form :deep(.el-form-item) { margin-bottom: var(--pms-spacing-16); }
.full-form :deep(.el-form-item__label) {
  font-size: var(--pms-font-size-14);
  color: var(--pms-color-text-secondary);
  font-weight: var(--pms-font-weight-medium);
}
.full-form :deep(.el-input),
.full-form :deep(.el-textarea),
.full-form :deep(.el-select) { width: 100%; }
.full-form :deep(.el-rate) { height: auto; }

@media (max-width: 767.98px) {
  .page { max-width: none; }
  .page-head--row :deep(.el-button) { flex: 0 0 auto; }
  .repair-grid { grid-template-columns: 1fr; gap: var(--pms-spacing-12); }
}
</style>
