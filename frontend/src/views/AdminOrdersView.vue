<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { pendingOrders, approveOrder, rejectOrder } from '@/api/admin'
import { ORDER_CATEGORY, ORDER_URGENCY, label } from '@/utils/labels'
import ResponsiveTable from '@/components/ResponsiveTable.vue'
import ResponsiveFilter from '@/components/ResponsiveFilter.vue'
import ResponsiveBatchActions from '@/components/ResponsiveBatchActions.vue'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const selection = ref([])

// 筛选（复用既有 pendingOrders(page, pageSize, category, keyword) 参数，不新增接口）
const filter = reactive({ category: '', keyword: '' })
const activeFilterCount = computed(() =>
  (filter.category ? 1 : 0) + (filter.keyword.trim() ? 1 : 0))

// 列配置：priority 高/中/低决定手机端卡片显示哪些列（high=显示，medium/low 仅桌面表格显示）
const columns = [
  { prop: 'id', label: '#', width: 70, priority: 'low' },
  { prop: 'houseId', label: '房屋', width: 90, priority: 'medium' },
  { prop: 'category', label: '类别', width: 110, priority: 'high', slot: 'category' },
  { prop: 'description', label: '描述', minWidth: 200, priority: 'high' },
  { prop: 'urgency', label: '紧急度', width: 110, priority: 'high', slot: 'urgency' },
  { prop: 'createdAt', label: '提交时间', width: 180, priority: 'high' }
]

const batchActions = [
  { key: 'approve', label: '批量通过（指派给自己）', type: 'primary' },
  { key: 'reject', label: '批量驳回', type: 'danger' }
]

const dialog = ref(false)
const current = ref(null)
const form = reactive({ assigneeId: '', reason: '' })
const mode = ref('approve')

async function load() {
  loading.value = true
  try {
    const data = await pendingOrders(
      page.value,
      pageSize.value,
      filter.category || undefined,
      filter.keyword.trim() || undefined
    )
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function refresh() {
  selection.value = []
  load()
}

function onSearch() {
  page.value = 1
  selection.value = []
  load()
}

function onReset() {
  filter.category = ''
  filter.keyword = ''
  page.value = 1
  selection.value = []
  load()
}

function onPageChange({ page: nextPage, pageSize: nextSize }) {
  page.value = nextPage
  if (nextSize && nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
  }
  selection.value = []
  load()
}

function open(row, type) {
  current.value = row
  mode.value = type
  form.assigneeId = ''
  form.reason = ''
  dialog.value = true
}

async function submit() {
  if (mode.value === 'approve') {
    await approveOrder(current.value.id, form.assigneeId ? Number(form.assigneeId) : undefined)
    ElMessage.success('已审核通过并派单')
  } else {
    if (!form.reason.trim()) {
      ElMessage.warning('请填写驳回理由')
      return
    }
    await rejectOrder(current.value.id, form.reason)
    ElMessage.success('已驳回')
  }
  dialog.value = false
  selection.value = []
  load()
}

/** 批量操作：逐条复用既有单条接口（不改接口），失败计数不中断其余记录 */
async function handleBatch(action) {
  const rows = [...selection.value]
  if (!rows.length) return

  if (action === 'approve') {
    try {
      await ElMessageBox.confirm(
        `确认通过所选 ${rows.length} 条工单并指派给自己？`, '批量通过',
        { type: 'warning', confirmButtonText: '确认通过', cancelButtonText: '取消' }
      )
    } catch {
      return
    }
    let ok = 0
    let fail = 0
    for (const row of rows) {
      try {
        await approveOrder(row.id)
        ok += 1
      } catch {
        fail += 1
      }
    }
    if (fail) ElMessage.warning(`批量通过完成：成功 ${ok} 条，失败 ${fail} 条`)
    else ElMessage.success(`已通过 ${ok} 条工单`)
  }

  if (action === 'reject') {
    let reason = ''
    try {
      const res = await ElMessageBox.prompt(
        '请输入批量驳回理由（将应用到所选工单）', '批量驳回',
        {
          type: 'warning',
          confirmButtonText: '确认驳回',
          cancelButtonText: '取消',
          inputType: 'textarea',
          inputPlaceholder: '如：信息不完整，请补充描述',
          inputValidator: (v) => (v && v.trim() ? true : '请填写驳回理由')
        }
      )
      reason = res.value.trim()
    } catch {
      return
    }
    let ok = 0
    let fail = 0
    for (const row of rows) {
      try {
        await rejectOrder(row.id, reason)
        ok += 1
      } catch {
        fail += 1
      }
    }
    if (fail) ElMessage.warning(`批量驳回完成：成功 ${ok} 条，失败 ${fail} 条`)
    else ElMessage.success(`已驳回 ${ok} 条工单`)
  }

  selection.value = []
  await load()
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">工单管理</h2>
      <p class="page-subtitle">审核住户报修并派单给维修工</p>
    </div>

    <div class="toolbar">
      <el-tag type="warning" effect="plain" round>待受理 {{ total }} 条</el-tag>
      <div class="toolbar-right">
        <ResponsiveBatchActions
          :actions="batchActions"
          :selected-count="selection.length"
          @action="handleBatch"
        />
        <el-button @click="refresh">刷新</el-button>
      </div>
    </div>

    <!-- 筛选栏：桌面内联，手机折叠为抽屉 -->
    <ResponsiveFilter :active-count="activeFilterCount" @search="onSearch" @reset="onReset">
      <el-select v-model="filter.category" placeholder="工单类别" clearable>
        <el-option v-for="(text, value) in ORDER_CATEGORY" :key="value" :label="text" :value="value" />
      </el-select>
      <el-input v-model="filter.keyword" placeholder="搜索描述关键字" clearable @keyup.enter="onSearch" />
    </ResponsiveFilter>

    <!-- 响应式表格：≥768 表格；<768 卡片（仅 high 优先级列 + 卡片底部操作） -->
    <ResponsiveTable
      v-model:selection="selection"
      :columns="columns"
      :data="list"
      :loading="loading"
      selectable
      row-key="id"
      empty-text="暂无待受理工单"
      :pagination="{ page, pageSize, total }"
      :hide-on-single-page="true"
      :actions-width="170"
      @page-change="onPageChange"
    >
      <template #category="{ row }">{{ label(ORDER_CATEGORY, row.category) }}</template>
      <template #urgency="{ row }">
        <el-tag
          :type="row.urgency === 'EMERGENCY' ? 'danger' : row.urgency === 'URGENT' ? 'warning' : 'info'"
          size="small"
        >
          {{ label(ORDER_URGENCY, row.urgency) }}
        </el-tag>
      </template>
      <template #actions="{ row }">
        <el-button type="primary" link @click="open(row, 'approve')">通过派单</el-button>
        <el-button type="danger" link @click="open(row, 'reject')">驳回</el-button>
      </template>
    </ResponsiveTable>

    <el-dialog v-model="dialog" :title="mode === 'approve' ? '审核通过并派单' : '驳回工单'" width="440px">
      <el-form label-width="90px">
        <template v-if="mode === 'approve'">
          <el-form-item label="维修工ID">
            <el-input v-model="form.assigneeId" placeholder="留空则指派给自己" />
          </el-form-item>
        </template>
        <template v-else>
          <el-form-item label="驳回理由">
            <el-input v-model="form.reason" type="textarea" :rows="3" placeholder="如：信息不完整，请补充照片" />
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" @click="submit">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: var(--pms-spacing-16); }
.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
}
.toolbar-right {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
}
</style>
