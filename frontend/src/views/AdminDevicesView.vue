<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api/request'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusLabel, statusOptions } from '@/config/statusMap'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import {
  listDevices, warrantyExpiring, createDevice, updateDevice,
  changeDeviceStatus, deleteDevice
} from '@/api/device'
import EmptyState from '@/components/EmptyState.vue'

const DEVICE_TYPE = {
  ELEVATOR: '电梯', FIRE: '消防', PUMP: '水泵', ACCESS: '门禁', SURVEILLANCE: '监控'
}
const deviceStatusOptions = statusOptions('DEVICE')

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const filter = reactive({ projectId: null, deviceType: '', status: '', keyword: '', warrantyExpiring: false })

const projects = ref([])
const buildings = ref({})   // projectId -> [{id, name}]

const dialog = ref(false)
const editingId = ref(null)
const saving = ref(false)
const form = reactive({
  name: '', deviceType: 'ELEVATOR', projectId: null, buildingId: null, location: '',
  brandModel: '', installDate: '', warrantyUntil: '', ownerName: '', status: 'NORMAL'
})

const statusSaving = ref(false)
const actingId = ref(null)
const statusDialog = ref(false)
const statusTarget = ref(null)
const newStatus = ref('NORMAL')

const remindList = ref([])
const remindDialog = ref(false)

const hasFilters = computed(() => Boolean(
  filter.projectId || filter.deviceType || filter.status || filter.keyword.trim() || filter.warrantyExpiring
))

const buildingOptions = computed(() => buildings.value[form.projectId] || [])

function daysLeft(date) {
  if (!date) return null
  const d = new Date(String(date).substring(0, 10) + 'T00:00:00')
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return Math.round((d - today) / 86400000)
}

function warrantyTag(date, status) {
  const d = daysLeft(date)
  if (d === null) return { text: '—', type: 'info' }
  if (d < 0) return { text: `${status === 'SCRAPPED' ? '已报废' : '已过期'}`, type: 'danger' }
  if (d <= 30) return { text: `剩 ${d} 天`, type: 'warning' }
  return { text: String(date).substring(0, 10), type: 'success' }
}

async function loadProjects() {
  const data = await request.get('/admin/projects', { params: { page: 1, pageSize: 50 } })
  projects.value = data.list || []
}

async function loadBuildings() {
  try {
    const tree = await request.get('/admin/properties/tree')
    const map = {}
    for (const p of tree || []) {
      map[p.projectId] = (p.buildings || []).map((b) => ({ id: b.buildingId, name: b.name }))
    }
    buildings.value = map
  } catch {
    buildings.value = {}
  }
}

async function load() {
  loading.value = true
  try {
    const data = await listDevices({
      page: page.value,
      pageSize: pageSize.value,
      projectId: filter.projectId || undefined,
      deviceType: filter.deviceType || undefined,
      status: filter.status || undefined,
      keyword: filter.keyword || undefined,
      warrantyExpiring: filter.warrantyExpiring ? true : undefined
    })
    list.value = data.list || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

async function loadReminders() {
  try {
    remindList.value = await warrantyExpiring({ projectId: filter.projectId || undefined, days: 30 })
  } catch {
    remindList.value = []
  }
}

function reset() {
  Object.assign(filter, { projectId: null, deviceType: '', status: '', keyword: '', warrantyExpiring: false })
  page.value = 1
  load()
  loadReminders()
}

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    name: '', deviceType: 'ELEVATOR',
    projectId: filter.projectId || (projects.value[0] && projects.value[0].id) || null,
    buildingId: null, location: '', brandModel: '', installDate: '', warrantyUntil: '',
    ownerName: '', status: 'NORMAL'
  })
  dialog.value = true
}

function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name, deviceType: row.device_type, projectId: row.project_id,
    buildingId: row.building_id || null, location: row.location || '',
    brandModel: row.brand_model || '', installDate: row.install_date ? String(row.install_date).substring(0, 10) : '',
    warrantyUntil: row.warranty_until ? String(row.warranty_until).substring(0, 10) : '',
    ownerName: row.owner_name || '', status: row.status
  })
  dialog.value = true
}

function onProjectChange() {
  form.buildingId = null
}

async function save() {
  if (!form.name || !form.projectId) {
    ElMessage.warning('请填写设备名称，并选择所属小区')
    return
  }
  saving.value = true
  try {
    const payload = {
      name: form.name, deviceType: form.deviceType, projectId: form.projectId,
      buildingId: form.buildingId || null, location: form.location || null,
      brandModel: form.brandModel || null, installDate: form.installDate || null,
      warrantyUntil: form.warrantyUntil || null, ownerName: form.ownerName || null,
      status: form.status
    }
    if (editingId.value) {
      await updateDevice(editingId.value, payload)
      ElMessage.success('设备已更新')
    } else {
      delete payload.status
      await createDevice(payload)
      ElMessage.success('设备已新增')
    }
    dialog.value = false
    await load()
    await loadReminders()
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

function openStatus(row) {
  statusTarget.value = row
  newStatus.value = row.status
  statusDialog.value = true
}

async function saveStatus() {
  if (statusSaving.value) return
  if (statusTarget.value.status === newStatus.value) {
    ElMessage.warning('设备状态没有变化')
    return
  }
  if (newStatus.value === 'SCRAPPED' || newStatus.value === 'DISABLED') {
    try {
      const msg = newStatus.value === 'SCRAPPED'
        ? DANGER_CONFIRM.scrapDevice(statusTarget.value.name)
        : DANGER_CONFIRM.disableDevice(statusTarget.value.name)
      await ElMessageBox.confirm(msg, '状态变更确认', { type: 'warning' })
    } catch {
      return
    }
  }
  statusSaving.value = true
  try {
    await changeDeviceStatus(statusTarget.value.id, newStatus.value)
    ElMessage.success('状态已变更')
    statusDialog.value = false
    await load()
    await loadReminders()
  } catch {
    // 拦截器已提示（报废后不可恢复等）
  } finally {
    statusSaving.value = false
  }
}

async function remove(row) {
  if (actingId.value) return
  try {
    await ElMessageBox.confirm(DANGER_CONFIRM.deleteDevice(row.name), '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    actingId.value = row.id
    await deleteDevice(row.id)
    ElMessage.success('已删除')
    await load()
    await loadReminders()
  } catch {
    // 错误提示由请求拦截器统一显示（42201 等业务码走集中映射）
  } finally {
    actingId.value = null
  }
}

function openReminders() {
  remindDialog.value = true
  loadReminders()
}

onMounted(async () => {
  await Promise.all([loadProjects(), loadBuildings()])
  await Promise.all([load(), loadReminders()])
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">设备管理</h2>
      <p class="page-subtitle">电梯 / 消防 / 水泵 / 门禁 / 监控 台账，含保修到期提醒</p>
    </div>

    <div class="toolbar">
      <el-select v-model="filter.projectId" placeholder="全部小区" clearable style="width: 170px" @change="page = 1; load(); loadReminders()">
        <el-option v-for="p in projects" :key="p.id" :label="p.name" :value="p.id" />
      </el-select>
      <el-select v-model="filter.deviceType" placeholder="全部类型" clearable style="width: 130px" @change="page = 1; load()">
        <el-option v-for="(label, key) in DEVICE_TYPE" :key="key" :label="label" :value="key" />
      </el-select>
      <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 130px" @change="page = 1; load()">
        <el-option v-for="opt in deviceStatusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>
      <el-input v-model="filter.keyword" placeholder="名称/位置/品牌/责任人" clearable style="width: 200px" @keyup.enter="page = 1; load()" />
      <el-checkbox v-model="filter.warrantyExpiring" @change="page = 1; load()">保修 30 天内到期</el-checkbox>
      <el-button type="primary" @click="page = 1; load()">查询</el-button>
      <el-button @click="reset">重置</el-button>
      <el-button type="primary" plain style="margin-left: auto" @click="openCreate">新增设备</el-button>
      <el-button type="warning" plain @click="openReminders">保修提醒 {{ remindList.length }}</el-button>
    </div>

    <el-alert
      v-if="remindList.length"
      type="warning"
      :closable="false"
      show-icon
      :title="`有 ${remindList.length} 台设备保修将在 30 天内到期，请及时联系维保`"
      style="cursor: pointer"
      @click="openReminders"
    />

    <el-table v-loading="loading && list.length > 0" :data="list" stripe empty-text="暂无设备">
        <template #empty>
          <div v-if="loading" style="padding: 12px 16px"><el-skeleton :rows="5" animated /></div>
          <EmptyState
            v-else
            title="暂无设备"
            description="还没有设备档案，可点击「新增设备」登记第一台设备。"
            :filtered="hasFilters"
            @clear="reset"
          />
        </template>
      <el-table-column prop="id" label="设备ID" width="80" />
      <el-table-column prop="name" label="名称" min-width="130" show-overflow-tooltip />
      <el-table-column label="类型" width="80">
        <template #default="{ row }">{{ DEVICE_TYPE[row.device_type] || row.device_type }}</template>
      </el-table-column>
      <el-table-column label="小区/楼栋" width="160">
        <template #default="{ row }">
          {{ row.project_name }}<span v-if="row.building_name"> / {{ row.building_name }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="location" label="位置" min-width="110" show-overflow-tooltip />
      <el-table-column prop="brand_model" label="品牌型号" min-width="130" show-overflow-tooltip />
      <el-table-column prop="install_date" label="安装日期" width="110">
        <template #default="{ row }">{{ row.install_date ? String(row.install_date).substring(0, 10) : '—' }}</template>
      </el-table-column>
      <el-table-column label="保修到期" width="120">
        <template #default="{ row }">
          <el-tag :type="warrantyTag(row.warranty_until, row.status).type" size="small">
            {{ warrantyTag(row.warranty_until, row.status).text }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <StatusBadge module="DEVICE" :status="row.status" size="sm" />
        </template>
      </el-table-column>
      <el-table-column prop="owner_name" label="责任人" width="90" />
      <el-table-column label="操作" width="180" fixed="right">
        <template #default="{ row }">
          <el-button type="primary" link @click="openEdit(row)">编辑</el-button>
          <el-button type="warning" link :disabled="row.status === 'SCRAPPED'" @click="openStatus(row)">状态</el-button>
          <el-button type="danger" link :loading="actingId === row.id" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-if="total > pageSize"
      v-model:current-page="page"
      :page-size="pageSize"
      :total="total"
      layout="total, prev, pager, next"
      style="margin-top: 14px"
      @current-change="load"
    />

    <el-dialog v-model="dialog" :title="editingId ? '编辑设备' : '新增设备'" width="560px">
      <el-form label-width="100px">
        <el-form-item label="设备名称" required>
          <el-input v-model="form.name" maxlength="100" />
        </el-form-item>
        <el-form-item label="类型" required>
          <el-select v-model="form.deviceType" style="width: 100%">
            <el-option v-for="(label, key) in DEVICE_TYPE" :key="key" :label="label" :value="key" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属小区" required>
          <el-select v-model="form.projectId" :disabled="!!editingId" style="width: 100%" @change="onProjectChange">
            <el-option v-for="p in projects" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属楼栋">
          <el-select v-model="form.buildingId" clearable placeholder="可不选" style="width: 100%">
            <el-option v-for="b in buildingOptions" :key="b.id" :label="b.name" :value="b.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="位置描述">
          <el-input v-model="form.location" maxlength="200" placeholder="如 1 号楼 1 层大厅" />
        </el-form-item>
        <el-form-item label="品牌型号">
          <el-input v-model="form.brandModel" maxlength="100" />
        </el-form-item>
        <el-form-item label="安装日期">
          <el-date-picker v-model="form.installDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="保修到期日">
          <el-date-picker v-model="form.warrantyUntil" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="责任人">
          <el-input v-model="form.ownerName" maxlength="50" />
        </el-form-item>
        <el-form-item v-if="editingId" label="状态">
          <el-select v-model="form.status" style="width: 100%">
            <el-option v-for="opt in deviceStatusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="statusDialog" title="变更设备状态" width="380px">
      <p v-if="statusTarget" class="hint">
        {{ statusTarget.name }}（当前：{{ statusLabel('DEVICE', statusTarget.status) }}）
      </p>
      <el-select v-model="newStatus" style="width: 100%">
        <el-option v-for="opt in deviceStatusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>
      <p class="hint" style="margin-top: 10px">状态变更会写入审计日志；报废后不可恢复。</p>
      <template #footer>
        <el-button @click="statusDialog = false">取消</el-button>
        <el-button type="primary" :loading="statusSaving" @click="saveStatus">确认变更</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="remindDialog" title="保修到期提醒（30 天内）" width="620px">
      <el-table :data="remindList" size="small" empty-text="暂无临近到期的设备">
        <el-table-column prop="name" label="名称" min-width="120" />
        <el-table-column label="类型" width="80">
          <template #default="{ row }">{{ DEVICE_TYPE[row.device_type] || row.device_type }}</template>
        </el-table-column>
        <el-table-column label="小区/楼栋" min-width="140">
          <template #default="{ row }">
            {{ row.project_name }}<span v-if="row.building_name"> / {{ row.building_name }}</span>
          </template>
        </el-table-column>
        <el-table-column label="保修到期" width="110">
          <template #default="{ row }">{{ String(row.warranty_until).substring(0, 10) }}</template>
        </el-table-column>
        <el-table-column label="剩余" width="90">
          <template #default="{ row }">
            <el-tag type="warning" size="small">{{ daysLeft(row.warranty_until) }} 天</el-tag>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="remindDialog = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.hint { color: var(--pms-muted); font-size: 12px; margin: 0; }
</style>
