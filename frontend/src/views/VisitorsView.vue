<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { myHouses, myVisitors, registerVisitor, cancelVisitor } from '@/api/visitor'

const VISIT_STATUS = {
  REGISTERED: '待审核', APPROVED: '已通过', ENTERED: '已到访',
  LEFT: '已离开', EXPIRED: '已过期', REJECTED: '已拒绝'
}
const statusType = {
  REGISTERED: 'info', APPROVED: 'success', ENTERED: 'success',
  LEFT: '', EXPIRED: 'warning', REJECTED: 'danger'
}

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const statusFilter = ref('')

const houses = ref([])
const dialog = ref(false)
const saving = ref(false)
const form = reactive({ houseId: null, visitorName: '', visitorPhone: '', visitAt: '' })
const visitAtOptions = {
  disabledDate: (d) => d.getTime() < Date.now() - 86400000
}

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

async function save() {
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
  saving.value = true
  try {
    const r = await registerVisitor({
      houseId: Number(form.houseId),
      visitorName: form.visitorName,
      visitorPhone: form.visitorPhone,
      visitAt: form.visitAt
    })
    ElMessage.success(`预约成功，预约码：${r.pass_code}`)
    dialog.value = false
    await load()
  } finally {
    saving.value = false
  }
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
      <el-select v-model="statusFilter" placeholder="全部状态" clearable style="width: 150px" @change="page = 1; load()">
        <el-option label="待审核" value="REGISTERED" />
        <el-option label="已通过" value="APPROVED" />
        <el-option label="已到访" value="ENTERED" />
        <el-option label="已过期" value="EXPIRED" />
        <el-option label="已拒绝" value="REJECTED" />
      </el-select>
      <el-button @click="load">刷新</el-button>
      <el-button type="primary" style="margin-left: auto" @click="openCreate">新增预约</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无访客预约">
      <el-table-column prop="visitor_name" label="访客" width="110" />
      <el-table-column prop="visitor_phone" label="手机号" width="130" />
      <el-table-column label="被访房屋" width="150">
        <template #default="{ row }">{{ row.building_no }} {{ row.room_no }}</template>
      </el-table-column>
      <el-table-column prop="visit_at" label="来访时间" width="170" />
      <el-table-column label="预约码" width="110">
        <template #default="{ row }"><b>{{ row.pass_code }}</b></template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="statusType[row.status] || 'info'">{{ VISIT_STATUS[row.status] || row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="110">
        <template #default="{ row }">
          <el-button v-if="row.status === 'REGISTERED'" type="danger" link @click="cancel(row)">取消预约</el-button>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-if="total > pageSize"
      v-model:current-page="page"
      :page-size="pageSize"
      :total="total"
      layout="total, prev, pager, next"
      @current-change="load"
    />

    <el-dialog v-model="dialog" title="新增访客预约" width="480px">
      <el-form label-width="96px">
        <el-form-item label="被访房屋" required>
          <el-select v-model="form.houseId" placeholder="选择房屋" style="width: 100%">
            <el-option v-for="h in houses" :key="h.id" :label="houseLabel(h)" :value="h.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="访客姓名" required>
          <el-input v-model="form.visitorName" maxlength="50" />
        </el-form-item>
        <el-form-item label="访客手机" required>
          <el-input v-model="form.visitorPhone" maxlength="11" placeholder="11 位手机号" />
        </el-form-item>
        <el-form-item label="来访时间" required>
          <el-date-picker
            v-model="form.visitAt"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="选择来访时间"
            style="width: 100%"
            :disabled-date="visitAtOptions.disabledDate"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">提交预约</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.muted { color: #c0c4cc; }
</style>
