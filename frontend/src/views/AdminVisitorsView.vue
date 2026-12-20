<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { adminVisitors, approveVisitor, rejectVisitor, verifyVisitor } from '@/api/visitor'
import ListPage from '@/components/ListPage.vue'
import ListActions from '@/components/ListActions.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusOptions } from '@/config/statusMap'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import { formatDateTime } from '@/utils/format'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const route = useRoute()
const filter = reactive({ status: String(route.query.status || 'REGISTERED'), keyword: '' })

const verifyDialog = ref(false)
const verifyCode = ref('')
const verifyResult = ref(null)
const verifying = ref(false)

const columns = [
  { prop: 'id', label: 'ID', width: 70, priority: 'low' },
  { prop: 'visitor_name', label: '访客', width: 100, priority: 'high' },
  { prop: 'visitor_phone', label: '手机号', width: 130, priority: 'high' },
  { prop: 'house', label: '被访房屋', width: 140, priority: 'medium', slot: 'house' },
  { prop: 'owner_name', label: '业主', width: 100, priority: 'medium' },
  { prop: 'visit_at', label: '来访时间', width: 170, priority: 'high', formatter: (row) => formatDateTime(row.visit_at) },
  { prop: 'pass_code', label: '预约码', width: 100, priority: 'high', slot: 'pass' },
  { prop: 'status', label: '状态', width: 100, priority: 'high', slot: 'status' }
]

const activeFilterCount = computed(() =>
  (filter.keyword.trim() ? 1 : 0) + (filter.status ? 1 : 0))

async function load() {
  loading.value = true
  try {
    const data = await adminVisitors({
      page: page.value,
      pageSize: pageSize.value,
      status: filter.status || undefined,
      keyword: filter.keyword || undefined
    })
    list.value = data.list || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

function reset() {
  filter.keyword = ''
  filter.status = ''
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

async function approve(row) {
  try {
    await approveVisitor(row.id)
    ElMessage.success('已通过')
    await load()
  } catch {
    // 拦截器提示
  }
}

async function reject(row) {
  try {
    await rejectVisitor(row.id)
    ElMessage.success('已拒绝')
    await load()
  } catch {
    // 拦截器提示
  }
}

function rowActions(row) {
  if (row.status !== 'REGISTERED') return []
  return [
    {
      key: 'approve', label: '通过', icon: 'check', type: 'success',
      confirm: `审核通过访客「${row.visitor_name}」的预约？`
    },
    {
      key: 'reject', label: '拒绝', icon: 'x', type: 'danger',
      confirm: DANGER_CONFIRM.rejectVisitor(row.visitor_name)
    }
  ]
}

function onRowAction(key, row) {
  if (key === 'approve') approve(row)
  else if (key === 'reject') reject(row)
}

function openVerify() {
  verifyCode.value = ''
  verifyResult.value = null
  verifyDialog.value = true
}

async function doVerify() {
  if (!/^\d{6}$/.test(verifyCode.value)) {
    ElMessage.warning('请填写 6 位预约码（纯数字）')
    return
  }
  verifying.value = true
  verifyResult.value = null
  try {
    verifyResult.value = await verifyVisitor(verifyCode.value)
    ElMessage.success('核验通过，已标记到访')
    await load()
  } catch {
    // 拦截器已提示原因
  } finally {
    verifying.value = false
  }
}

watch(
  () => route.query.status,
  (status) => {
    if (status !== undefined) {
      filter.status = String(status || '')
      page.value = 1
      load()
    }
  }
)

onMounted(load)
</script>

<template>
  <ListPage
    title="访客管理"
    subtitle="审核业主提交的访客预约；门岗按预约码核验放行"
    :columns="columns"
    :data="list"
    :loading="loading"
    :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
    :hide-on-single-page="true"
    empty-text="暂无访客预约"
    empty-hint="可调整状态/关键字筛选，或点击右上角「核验预约码」现场放行"
    :active-filter-count="activeFilterCount"
    :actions-width="80"
    @search="search"
    @reset="reset"
    @page-change="onPageChange"
  >
    <template #header-actions>
      <el-button type="success" @click="openVerify">核验预约码</el-button>
    </template>
    <template #filters>
      <el-input v-model="filter.keyword" placeholder="访客姓名 / 手机号 / 预约码" clearable @keyup.enter="search" />
      <el-select v-model="filter.status" placeholder="全部状态" clearable>
          <el-option v-for="opt in statusOptions('VISITOR')" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>
    </template>
    <template #house="{ row }">{{ row.building_no }} {{ row.room_no }}</template>
    <template #pass="{ row }"><b>{{ row.pass_code }}</b></template>
    <template #status="{ row }">
      <StatusBadge module="VISITOR" :status="row.status" size="sm" />
    </template>
    <template #row-actions="{ row }">
      <ListActions v-if="rowActions(row).length" :row="row" :actions="rowActions(row)" @action="onRowAction" />
      <span v-else class="muted">—</span>
    </template>
  </ListPage>

  <ResponsiveSheet v-model="verifyDialog" title="门岗核验预约码" width="420px" drawer-size="64%">
    <el-form label-width="80px">
      <el-form-item label="预约码">
        <el-input v-model="verifyCode" maxlength="6" placeholder="6 位数字" @keyup.enter="doVerify" />
      </el-form-item>
    </el-form>
    <el-alert
      v-if="verifyResult"
      type="success"
      :closable="false"
      show-icon
      :title="`核验成功：${verifyResult.visitor_name} → ${verifyResult.building_no} ${verifyResult.room_no}`"
    />
    <template #footer>
      <el-button @click="verifyDialog = false">关闭</el-button>
      <el-button type="primary" :loading="verifying" @click="doVerify">核验并标记到访</el-button>
    </template>
  </ResponsiveSheet>
</template>

<style scoped>
.muted { color: var(--pms-color-text-placeholder); }
</style>
