<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listRepairOrders, reviewableOrders, reviewedOrders, createRepairOrder, cancelRepairOrder, createReview } from '@/api/repair'
import { orderDisplayStatus } from '@/config/statusMap'
import { uploadAttachment } from '@/api/attachment'
import { ORDER_CATEGORY, label } from '@/utils/labels'
import { useSubmitGuard } from '@/composables/useSubmitGuard'
import ResponsiveTable from '@/components/ResponsiveTable.vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import ImageUploader from '@/components/ImageUploader.vue'
import StatusBadge from '@/components/StatusBadge.vue'

const route = useRoute()
const loading = ref(false)
const list = ref([])
const dialog = ref(false)
const form = reactive({ houseId: 1, category: 'WATER', urgency: 'NORMAL', description: '', images: [] })

const reviewDialog = ref(false)
const reviewTarget = ref(null)
const reviewForm = reactive({ rating: 5, content: '' })

const columns = [
  { prop: 'category', label: '类别', width: 100, priority: 'high', slot: 'category' },
  { prop: 'description', label: '描述', minWidth: 180, priority: 'high' },
  { prop: 'status', label: '状态', width: 110, priority: 'high', slot: 'status' },
  { prop: 'sellerLevel', label: '卖家等级', width: 100, priority: 'medium', slot: 'level' },
  { prop: 'createdAt', label: '提交时间', width: 170, priority: 'medium' }
]

async function load() {
  loading.value = true
  try {
    const data = await listRepairOrders({ page: 1, pageSize: 50, sort: 'latest' })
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
    // 在办工单 + 已完成待评价 + 已完成已评价（后端 reviewed 列表）合并展示，状态由集中映射派生「已评价」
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

function resetRepairForm() {
  Object.assign(form, {
    houseId: 1,
    category: 'WATER',
    urgency: 'NORMAL',
    description: '',
    images: []
  })
}

function openCreate() {
  resetRepairForm()
  dialog.value = true
}

const { submitting, run: runSubmit } = useSubmitGuard(async () => {
  if (!form.description.trim()) {
    ElMessage.warning('请说明需要维修的问题')
    return
  }
  const created = await createRepairOrder({
    houseId: Number(form.houseId),
    category: form.category,
    urgency: form.urgency,
    description: form.description
  })
  // 图片走既有统一附件接口（REPAIR_ORDER）逐张上传，失败不影响工单本身
  let failed = 0
  if (form.images.length && created?.id) {
    for (const file of form.images) {
      try {
        await uploadAttachment(file, 'REPAIR_ORDER', created.id)
      } catch {
        failed += 1
      }
    }
  } else if (form.images.length) {
    failed = form.images.length
  }
  if (failed) ElMessage.warning(`报修已提交，${failed} 张图片上传失败`)
  else ElMessage.success('报修已提交')
  dialog.value = false
  resetRepairForm()
  load()
})

function submit() {
  return runSubmit()
}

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

async function cancel(row) {
  try {
    await ElMessageBox.confirm('确认撤销这条报修？', '撤销确认')
  } catch {
    return
  }
  await cancelRepairOrder(row.id)
  ElMessage.success('已撤销')
  load()
}

onMounted(async () => {
  await load()
  if (route.query.new === '1') openCreate()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">我的报修</h2>
      <p class="page-subtitle">提交报修并跟踪处理进度</p>
    </div>
    <div class="toolbar">
      <el-button type="primary" @click="openCreate">新建报修</el-button>
      <el-button @click="load">刷新</el-button>
    </div>

    <ResponsiveTable
      :columns="columns"
      :data="list"
      :loading="loading"
      row-key="id"
      empty-text="暂无报修"
      :actions-width="130"
    >
      <template #category="{ row }">{{ label(ORDER_CATEGORY, row.category) }}</template>
      <template #status="{ row }">
        <StatusBadge module="REPAIR_ORDER" :status="orderDisplayStatus(row)" size="sm" />
      </template>
      <template #level="{ row }">
        <el-tag v-if="row.sellerLevel" effect="dark" round size="small">{{ row.sellerLevel }}</el-tag>
        <span v-else class="muted">—</span>
      </template>
      <template #actions="{ row }">
        <el-button v-if="row.status === 'PENDING'" type="danger" link @click="cancel(row)">撤销</el-button>
        <el-button v-if="row.status === 'COMPLETED' && !row.reviewed" type="primary" link @click="openReview(row)">评价</el-button>
        <span v-if="row.status !== 'PENDING' && !(row.status === 'COMPLETED' && !row.reviewed)" class="muted">—</span>
      </template>
    </ResponsiveTable>

    <!-- 新建报修：手机底部抽屉 / PC 居中弹窗；图片支持拍照 + 多选预览 -->
    <ResponsiveSheet v-model="dialog" title="新建报修" width="520px" drawer-size="88%">
      <el-form label-position="top" class="full-form">
        <el-form-item label="房屋ID">
          <el-input v-model="form.houseId" placeholder="如 1" inputmode="numeric" />
        </el-form-item>
        <el-form-item label="类别">
          <el-select v-model="form.category" style="width: 100%">
            <el-option label="水暖" value="WATER" />
            <el-option label="电气" value="ELECTRIC" />
            <el-option label="门窗" value="DOOR" />
            <el-option label="其他" value="OTHER" />
          </el-select>
        </el-form-item>
        <el-form-item label="紧急程度">
          <el-select v-model="form.urgency" style="width: 100%">
            <el-option label="普通" value="NORMAL" />
            <el-option label="紧急" value="URGENT" />
            <el-option label="特急" value="EMERGENCY" />
          </el-select>
        </el-form-item>
        <el-form-item label="问题描述">
          <el-input v-model="form.description" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="请描述具体问题" />
        </el-form-item>
        <el-form-item label="现场图片（选填）">
          <ImageUploader v-model="form.images" :max="6" :max-size-mb="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">提交报修</el-button>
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
.toolbar { display: flex; justify-content: space-between; gap: var(--pms-spacing-8); }
.muted { color: var(--pms-color-text-placeholder); }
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
  .toolbar :deep(.el-button) { flex: 1; }
}
</style>
