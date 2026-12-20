<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { myHouses, myVisitors, registerVisitor, cancelVisitor } from '@/api/visitor'
import { useSubmitGuard } from '@/composables/useSubmitGuard'
import ResponsiveTable from '@/components/ResponsiveTable.vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import ResponsiveDatePicker from '@/components/ResponsiveDatePicker.vue'
import StatusBadge from '@/components/StatusBadge.vue'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const statusFilter = ref('')

const houses = ref([])
const dialog = ref(false)
const form = reactive({ houseId: null, visitorName: '', visitorPhone: '', visitAt: '' })
const visitAtOptions = {
  disabledDate: (d) => d.getTime() < Date.now() - 86400000
}
const minVisitDate = new Date(Date.now() - 86400000)

const columns = [
  { prop: 'visitor_name', label: '访客', width: 100, priority: 'high' },
  { prop: 'visitor_phone', label: '手机号', width: 120, priority: 'high' },
  { prop: 'house', label: '被访房屋', width: 140, priority: 'medium', slot: 'house' },
  { prop: 'visit_at', label: '来访时间', width: 165, priority: 'high' },
  { prop: 'pass_code', label: '预约码', width: 100, priority: 'high', slot: 'pass' },
  { prop: 'status', label: '状态', width: 100, priority: 'high', slot: 'status' }
]

async function loadHouses() {
  try {
    houses.value = await myHouses()
    if (!form.houseId && houses.value.length) form.houseId = houses.value[0].id
  } catch {
    houses.value = []
  }
}

async function load() {
  loading.value = true
  try {
    const data = await myVisitors({
      page: page.value,
      pageSize: pageSize.value,
      status: statusFilter.value || undefined
    })
    list.value = data.list || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, {
    houseId: houses.value.length ? houses.value[0].id : null,
    visitorName: '', visitorPhone: '', visitAt: ''
  })
  dialog.value = true
}

function houseLabel(h) {
  return `${h.building_no || ''} ${h.unit_no || ''} 单元 ${h.room_no || ''}`.replace(/\s+/g, ' ').trim()
}

const { submitting: saving, run: runSave } = useSubmitGuard(async () => {
  if (!form.houseId) {
    ElMessage.warning('请先选择被访房屋（若您名下暂无房屋，请先联系物业绑定）')
    return
  }
  if (!form.visitorName || !/^1\d{10}$/.test(form.visitorPhone)) {
    ElMessage.warning('请填写访客姓名与 11 位手机号')
    return
  }
  if (!form.visitAt) {
    ElMessage.warning('请选择来访时间')
    return
  }
  const r = await registerVisitor({
    houseId: Number(form.houseId),
    visitorName: form.visitorName,
    visitorPhone: form.visitorPhone,
    visitAt: form.visitAt
  })
  ElMessage.success(`预约成功，预约码：${r.pass_code}`)
  dialog.value = false
  await load()
})

function save() {
  return runSave()
}

function onFilterChange() {
  page.value = 1
  load()
}

function onPageChange({ page: nextPage, pageSize: nextSize }) {
  page.value = nextPage
  if (nextSize && nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
  }
  load()
}

async function cancel(row) {
  try {
    await ElMessageBox.confirm(`确认取消访客「${row.visitor_name}」的预约？`, '取消确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await cancelVisitor(row.id)
    ElMessage.success('已取消')
    await load()
  } catch {
    // 拦截器提示
  }
}

onMounted(async () => {
  await loadHouses()
  await load()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">访客预约</h2>
      <p class="page-subtitle">为来访亲友预约登记，物业审核通过后凭 6 位预约码到访</p>
    </div>

    <div class="toolbar">
      <el-select v-model="statusFilter" placeholder="全部状态" clearable class="status-select" @change="onFilterChange">
        <el-option label="待审核" value="REGISTERED" />
        <el-option label="已通过" value="APPROVED" />
        <el-option label="已到访" value="ENTERED" />
        <el-option label="已过期" value="EXPIRED" />
        <el-option label="已拒绝" value="REJECTED" />
      </el-select>
      <el-button @click="load">刷新</el-button>
      <el-button type="primary" class="create-btn" @click="openCreate">新增预约</el-button>
    </div>

    <ResponsiveTable
      :columns="columns"
      :data="list"
      :loading="loading"
      row-key="id"
      empty-text="暂无访客预约"
      :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
      :hide-on-single-page="true"
      :actions-width="110"
      @page-change="onPageChange"
    >
      <template #house="{ row }">{{ row.building_no }} {{ row.room_no }}</template>
      <template #pass="{ row }"><b>{{ row.pass_code }}</b></template>
      <template #status="{ row }">
        <StatusBadge module="VISITOR" :status="row.status" size="sm" />
      </template>
      <template #actions="{ row }">
        <el-button v-if="row.status === 'REGISTERED'" type="danger" link @click="cancel(row)">取消预约</el-button>
        <span v-else class="muted">—</span>
      </template>
    </ResponsiveTable>

    <!-- 新增访客预约：手机底部抽屉 / PC 居中弹窗；移动端原生日期选择 -->
    <ResponsiveSheet v-model="dialog" title="新增访客预约" width="480px" drawer-size="86%">
      <el-form label-position="top" class="full-form">
        <el-form-item label="被访房屋" required>
          <el-select v-model="form.houseId" placeholder="选择房屋" style="width: 100%">
            <el-option v-for="h in houses" :key="h.id" :label="houseLabel(h)" :value="h.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="访客姓名" required>
          <el-input v-model="form.visitorName" maxlength="50" placeholder="访客姓名" />
        </el-form-item>
        <el-form-item label="访客手机" required>
          <el-input v-model="form.visitorPhone" maxlength="11" inputmode="numeric" placeholder="11 位手机号" />
        </el-form-item>
        <el-form-item label="来访时间" required>
          <ResponsiveDatePicker
            v-model="form.visitAt"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="选择来访时间"
            :disabled-date="visitAtOptions.disabledDate"
            :min-date="minVisitDate"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">提交预约</el-button>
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
.toolbar { display: flex; gap: var(--pms-spacing-8); flex-wrap: wrap; align-items: center; }
.status-select { width: 150px; }
.create-btn { margin-left: auto; }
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

@media (max-width: 767.98px) {
  .page { max-width: none; }
  .status-select { flex: 1 1 130px; width: auto; }
  .create-btn { margin-left: 0; flex: 1 1 100%; }
}
</style>
