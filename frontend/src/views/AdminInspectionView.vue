<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request, { TOKEN_KEY } from '@/api/request'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusOptions } from '@/config/statusMap'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import { resolveErrorMessage } from '@/config/errorCodes'
import {
  listPlans, createPlan, updatePlan, changePlanStatus, deletePlan,
  generatePlanTasks, generateAllTasks, listTasks, listRecords, submitRecord
} from '@/api/inspection'

const route = useRoute()
const router = useRouter()
const PLAN_TYPES = { DAILY: '日检', WEEKLY: '周检', MONTHLY: '月检', YEARLY: '年检' }
const planStatusOptions = statusOptions('INSPECTION_PLAN')
const taskStatusOptions = statusOptions('INSPECTION_TASK')
const resultOptions = statusOptions('INSPECTION_RESULT')

const activeTab = ref(['plans', 'tasks', 'records'].includes(String(route.query.tab || '')) ? String(route.query.tab) : 'plans')

// ---------------- 计划 ----------------
const projects = ref([])
const planFilter = reactive({ projectId: null, inspectionType: '', status: '', keyword: '' })
const planLoading = ref(false)
const plans = ref([])
const planTotal = ref(0)
const planPage = ref(1)
const planPageSize = ref(10)

const planDialog = ref(false)
const editingPlanId = ref(null)
const savingPlan = ref(false)
const planForm = reactive({
  name: '', projectId: null, targetMode: 'device', deviceId: null, area: '',
  inspectionType: 'DAILY', ownerName: '', cronExpr: '', status: 'ACTIVE'
})
const deviceOptions = ref([])

const planColumns = [
  { prop: 'id', label: '计划ID', width: '80' },
  { prop: 'name', label: '计划名称', 'min-width': '120' },
  { prop: 'project_name', label: '小区', 'min-width': '120' },
  { prop: 'device_name', label: '设备/区域', 'min-width': '140' },
  { prop: 'inspection_type', label: '类型', width: '80' },
  { prop: 'owner_name', label: '负责人', width: '90' },
  { prop: 'cron_expr', label: 'cron', width: '120' },
  { prop: 'status', label: '状态', width: '80' }
]
const columns = planColumns

const token = computed(() => localStorage.getItem(TOKEN_KEY) || '')
const uploadHeaders = computed(() => ({ Authorization: `Bearer ${token.value}` }))

async function loadProjects() {
  try {
    // 使用房产结构树获取项目（STAFF/ADMIN 均有 house:read；/admin/projects 需要 project:read，员工无权限）
    const tree = await request.get('/admin/properties/tree', { silentError: true, skipProjectScope: true })
    projects.value = (tree || []).map((p) => ({ id: p.projectId, name: p.projectName || '小区' }))
  } catch {
    projects.value = []
  }
}

async function loadDevices(projectId) {
  if (!projectId) {
    deviceOptions.value = []
    return
  }
  try {
    const data = await request.get('/admin/devices', { params: { projectId, page: 1, pageSize: 50 } })
    deviceOptions.value = data.list || []
  } catch {
    deviceOptions.value = []
  }
}

async function loadPlans() {
  planLoading.value = true
  try {
    const data = await listPlans({
      page: planPage.value,
      pageSize: planPageSize.value,
      projectId: planFilter.projectId || undefined,
      inspectionType: planFilter.inspectionType || undefined,
      status: planFilter.status || undefined,
      keyword: planFilter.keyword || undefined
    })
    plans.value = data.list || []
    planTotal.value = data.total || 0
  } finally {
    planLoading.value = false
  }
}

function openCreatePlan() {
  editingPlanId.value = null
  Object.assign(planForm, {
    name: '', projectId: planFilter.projectId || (projects.value[0] && projects.value[0].id) || null,
    targetMode: 'device', deviceId: null, area: '', inspectionType: 'DAILY',
    ownerName: '', cronExpr: '', status: 'ACTIVE'
  })
  loadDevices(planForm.projectId)
  planDialog.value = true
}

function openEditPlan(row) {
  editingPlanId.value = row.id
  Object.assign(planForm, {
    name: row.name, projectId: row.project_id,
    targetMode: row.device_id ? 'device' : 'area',
    deviceId: row.device_id || null, area: row.area || '',
    inspectionType: row.inspection_type, ownerName: row.owner_name || '',
    cronExpr: row.cron_expr || '', status: row.status
  })
  loadDevices(row.project_id)
  planDialog.value = true
}

function onPlanProjectChange() {
  planForm.deviceId = null
  loadDevices(planForm.projectId)
}

async function savePlan() {
  if (!planForm.name || !planForm.projectId) {
    ElMessage.warning('请填写计划名称，并选择小区')
    return
  }
  if (planForm.targetMode === 'device' && !planForm.deviceId) {
    ElMessage.warning('请选择设备，或者改为按区域巡检')
    return
  }
  if (planForm.targetMode === 'area' && !planForm.area) {
    ElMessage.warning('请填写巡检区域名称')
    return
  }
  savingPlan.value = true
  try {
    const payload = {
      name: planForm.name,
      projectId: planForm.projectId,
      deviceId: planForm.targetMode === 'device' ? planForm.deviceId : null,
      area: planForm.targetMode === 'area' ? planForm.area : null,
      inspectionType: planForm.inspectionType,
      ownerName: planForm.ownerName || null,
      cronExpr: planForm.cronExpr || null,
      status: planForm.status
    }
    if (editingPlanId.value) {
      await updatePlan(editingPlanId.value, payload)
      ElMessage.success('计划已更新')
    } else {
      delete payload.status
      await createPlan(payload)
      ElMessage.success('计划已创建')
    }
    planDialog.value = false
    await loadPlans()
  } catch {
    // 拦截器已提示
  } finally {
    savingPlan.value = false
  }
}

async function togglePlanStatus(row) {
  const to = row.status === 'ACTIVE' ? 'PAUSED' : 'ACTIVE'
  try {
    await ElMessageBox.confirm(to === 'ACTIVE' ? `确认启用巡检计划「${row.name}」？启用后会自动按周期生成任务。` : DANGER_CONFIRM.pauseInspectionPlan(row.name), '状态变更', { type: to === 'ACTIVE' ? 'info' : 'warning' })
  } catch {
    return
  }
  try {
    await changePlanStatus(row.id, to)
    ElMessage.success('已更新')
    await loadPlans()
  } catch {
    // 拦截器已提示
  }
}

async function removePlan(row) {
  try {
    await ElMessageBox.confirm(DANGER_CONFIRM.deleteInspectionPlan(row.name), '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deletePlan(row.id)
    ElMessage.success('已删除')
    await loadPlans()
  } catch {
    // 拦截器已提示
  }
}

async function generateOne(row) {
  try {
    const r = await generatePlanTasks(row.id)
    ElMessage.success(r.created > 0 ? '已生成本周期任务' : '本周期任务已存在，未重复生成')
    await loadTasks()
  } catch {
    // 拦截器已提示
  }
}

async function generateAll() {
  try {
    const r = await generateAllTasks()
    ElMessage.success(`本次生成 ${r.created} 条任务（已存在的周期不会重复生成）`)
    await loadTasks()
  } catch {
    // 拦截器已提示
  }
}

// ---------------- 任务 ----------------
const taskLoading = ref(false)
const tasks = ref([])
const taskTotal = ref(0)
const taskPage = ref(1)
const taskPageSize = ref(10)
const taskStatusFilter = ref(String(route.query.status || 'PENDING'))
const plannedDateFilter = ref(String(route.query.plannedDate || ''))

async function loadTasks() {
  taskLoading.value = true
  try {
    if (plannedDateFilter.value) {
      // 现有任务接口没有日期筛选：按今天计划时间聚合过滤（分页由前端切片）
      let page = 1
      const all = []
      while (page <= 50) {
        const data = await listTasks({ page, pageSize: 50, status: taskStatusFilter.value || undefined })
        const rows = data.list || []
        all.push(...rows)
        if (all.length >= Number(data.total || 0) || rows.length === 0) break
        page += 1
      }
      const filtered = all.filter((task) => String(task.planned_at || '').slice(0, 10) === plannedDateFilter.value)
      taskTotal.value = filtered.length
      const start = (taskPage.value - 1) * taskPageSize.value
      tasks.value = filtered.slice(start, start + taskPageSize.value)
    } else {
      const data = await listTasks({
        page: taskPage.value,
        pageSize: taskPageSize.value,
        status: taskStatusFilter.value || undefined
      })
      tasks.value = data.list || []
      taskTotal.value = data.total || 0
    }
  } finally {
    taskLoading.value = false
  }
}

function clearPlannedDate() {
  plannedDateFilter.value = ''
  taskPage.value = 1
  const query = { ...route.query, tab: 'tasks' }
  delete query.plannedDate
  router.replace({ path: route.path, query })
  loadTasks()
}

// ---------------- 提交巡检 ----------------
const submitDialog = ref(false)
const submitTarget = ref(null)
const submitting = ref(false)
const submitForm = reactive({ result: 'NORMAL', abnormalDesc: '', images: [] })
const uploadList = ref([])

function openSubmit(row) {
  submitTarget.value = row
  submitForm.result = 'NORMAL'
  submitForm.abnormalDesc = ''
  submitForm.images = []
  uploadList.value = []
  submitDialog.value = true
}

function onUploadSuccess(resp) {
  if (resp && resp.code === 0 && resp.data && resp.data.url) {
    submitForm.images.push(resp.data.url)
  } else {
    ElMessage.error(resolveErrorMessage({ code: resp?.code, message: resp?.message, audience: 'admin' }))
  }
}

function onUploadRemove(file) {
  const url = file.response && file.response.data ? file.response.data.url : null
  if (url) submitForm.images = submitForm.images.filter((x) => x !== url)
}

async function doSubmit() {
  if (submitForm.result === 'ABNORMAL' && !submitForm.abnormalDesc.trim()) {
    ElMessage.warning('巡检结果为异常时，请填写异常说明')
    return
  }
  submitting.value = true
  try {
    const r = await submitRecord({
      planId: submitTarget.value.plan_id,
      taskId: submitTarget.value.id,
      result: submitForm.result,
      abnormalDesc: submitForm.abnormalDesc || null,
      images: submitForm.images
    })
    if (r.repair_order_id) {
      ElMessage.success(`已提交，异常已自动生成工单 #${r.repair_order_id}`)
    } else {
      ElMessage.success('巡检记录已提交')
    }
    submitDialog.value = false
    await loadTasks()
    await loadRecords()
  } catch {
    // 拦截器已提示
  } finally {
    submitting.value = false
  }
}

// ---------------- 记录 ----------------
const recordLoading = ref(false)
const records = ref([])
const recordTotal = ref(0)
const recordPage = ref(1)
const recordPageSize = ref(10)
const recordFilter = reactive({ result: '', planId: null })

async function loadRecords() {
  recordLoading.value = true
  try {
    const data = await listRecords({
      page: recordPage.value,
      pageSize: recordPageSize.value,
      result: recordFilter.result || undefined,
      planId: recordFilter.planId || undefined
    })
    records.value = data.list || []
    recordTotal.value = data.total || 0
  } finally {
    recordLoading.value = false
  }
}

function splitImages(urls) {
  return urls ? String(urls).split(',').filter(Boolean) : []
}

onMounted(async () => {
  await Promise.allSettled([loadProjects(), loadPlans(), loadTasks(), loadRecords()])
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">巡检管理</h2>
      <p class="page-subtitle">巡检计划 → 每周期自动生成待巡检任务 → 巡检人提交记录 → 异常自动生成维修工单</p>
    </div>

    <el-tabs v-model="activeTab" @tab-change="(t) => { if (t === 'tasks') loadTasks(); if (t === 'records') loadRecords() }">
      <!-- ============ 计划 ============ -->
      <el-tab-pane label="巡检计划" name="plans">
        <div class="toolbar">
          <el-select v-model="planFilter.projectId" placeholder="全部小区" clearable style="width: 170px">
            <el-option v-for="p in projects" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
          <el-select v-model="planFilter.inspectionType" placeholder="全部类型" clearable style="width: 120px">
            <el-option v-for="(label, key) in PLAN_TYPES" :key="key" :label="label" :value="key" />
          </el-select>
          <el-select v-model="planFilter.status" placeholder="全部状态" clearable style="width: 120px">
            <el-option v-for="opt in planStatusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
          <el-input v-model="planFilter.keyword" placeholder="名称/负责人/区域" clearable style="width: 190px" @keyup.enter="planPage = 1; loadPlans()" />
          <el-button type="primary" @click="planPage = 1; loadPlans()">查询</el-button>
          <el-button type="primary" plain style="margin-left: auto" @click="openCreatePlan">新增计划</el-button>
        </div>

        <el-table v-loading="planLoading" :data="plans" stripe empty-text="暂无巡检计划">
          <el-table-column prop="id" label="计划ID" width="80" />
          <el-table-column prop="name" label="计划名称" min-width="130" show-overflow-tooltip />
          <el-table-column prop="project_name" label="小区" min-width="120" />
          <el-table-column label="设备 / 区域" min-width="150">
            <template #default="{ row }">
              <template v-if="row.device_id">设备：{{ row.device_name }}</template>
              <template v-else>区域：{{ row.area }}</template>
            </template>
          </el-table-column>
          <el-table-column label="类型" width="80">
            <template #default="{ row }">{{ PLAN_TYPES[row.inspection_type] || row.inspection_type }}</template>
          </el-table-column>
          <el-table-column prop="owner_name" label="负责人" width="90" />
          <el-table-column prop="cron_expr" label="cron" width="130" show-overflow-tooltip />
          <el-table-column label="状态" width="80">
            <template #default="{ row }">
              <StatusBadge module="INSPECTION_PLAN" :status="row.status" size="sm" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="230" fixed="right">
            <template #default="{ row }">
              <el-button type="primary" link @click="openEditPlan(row)">编辑</el-button>
              <el-button type="success" link @click="generateOne(row)">生成任务</el-button>
              <el-button type="warning" link @click="togglePlanStatus(row)">{{ row.status === 'ACTIVE' ? '暂停' : '启用' }}</el-button>
              <el-button type="danger" link @click="removePlan(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>

        <el-pagination
          v-if="planTotal > planPageSize"
          v-model:current-page="planPage"
          :page-size="planPageSize"
          :total="planTotal"
          layout="total, prev, pager, next"
          style="margin-top: 12px"
          @current-change="loadPlans"
        />
      </el-tab-pane>

      <!-- ============ 任务 ============ -->
      <el-tab-pane label="待巡检任务" name="tasks">
        <div class="toolbar">
          <el-select v-model="taskStatusFilter" placeholder="全部状态" clearable style="width: 140px" @change="taskPage = 1; loadTasks()">
            <el-option v-for="opt in taskStatusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
          <el-tag
            v-if="plannedDateFilter"
            type="warning"
            effect="plain"
            closable
            @close="clearPlannedDate"
          >计划日期：{{ plannedDateFilter }}</el-tag>
          <el-button @click="loadTasks">刷新</el-button>
          <el-button type="primary" plain style="margin-left: auto" @click="generateAll">立即生成全部计划任务</el-button>
        </div>

        <el-table v-loading="taskLoading" :data="tasks" stripe empty-text="暂无巡检任务">
          <el-table-column prop="id" label="任务ID" width="80" />
          <el-table-column prop="plan_name" label="计划" min-width="130" show-overflow-tooltip />
          <el-table-column label="类型" width="80">
            <template #default="{ row }">{{ PLAN_TYPES[row.inspection_type] || row.inspection_type }}</template>
          </el-table-column>
          <el-table-column label="设备 / 区域" min-width="140">
            <template #default="{ row }">
              <template v-if="row.device_id">{{ row.device_name }}</template>
              <template v-else>{{ row.area }}</template>
            </template>
          </el-table-column>
          <el-table-column prop="period_key" label="周期键" width="120" />
          <el-table-column prop="planned_at" label="计划时间" width="170" />
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <StatusBadge module="INSPECTION_TASK" :status="row.status" size="sm" />
            </template>
          </el-table-column>
          <el-table-column prop="inspector_name" label="巡检人" width="90" />
          <el-table-column label="操作" width="120" fixed="right">
            <template #default="{ row }">
              <el-button
                v-if="row.status === 'PENDING' || row.status === 'IN_PROGRESS'"
                type="primary" link @click="openSubmit(row)"
              >提交巡检</el-button>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
        </el-table>

        <el-pagination
          v-if="taskTotal > taskPageSize"
          v-model:current-page="taskPage"
          :page-size="taskPageSize"
          :total="taskTotal"
          layout="total, prev, pager, next"
          style="margin-top: 12px"
          @current-change="loadTasks"
        />
      </el-tab-pane>

      <!-- ============ 记录 ============ -->
      <el-tab-pane label="巡检记录" name="records">
        <div class="toolbar">
          <el-select v-model="recordFilter.result" placeholder="全部结果" clearable style="width: 130px" @change="recordPage = 1; loadRecords()">
            <el-option v-for="opt in resultOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
          <el-button @click="loadRecords">刷新</el-button>
        </div>

        <el-table v-loading="recordLoading" :data="records" stripe empty-text="暂无巡检记录">
          <el-table-column prop="id" label="记录ID" width="80" />
          <el-table-column prop="plan_name" label="计划" min-width="130" show-overflow-tooltip />
          <el-table-column prop="inspector_name" label="巡检人" width="90" />
          <el-table-column prop="inspected_at" label="巡检时间" width="170" />
          <el-table-column label="结果" width="80">
            <template #default="{ row }">
              <StatusBadge module="INSPECTION_RESULT" :status="row.result" size="sm" />
            </template>
          </el-table-column>
          <el-table-column prop="abnormal_desc" label="异常描述" min-width="160" show-overflow-tooltip />
          <el-table-column label="图片" width="150">
            <template #default="{ row }">
              <template v-if="splitImages(row.image_urls).length">
                <el-image
                  v-for="(img, i) in splitImages(row.image_urls).slice(0, 3)"
                  :key="i" :src="img" :preview-src-list="splitImages(row.image_urls)" :initial-index="i"
                  style="width: 36px; height: 36px; margin-right: 4px; border-radius: 4px"
                  fit="cover"
                />
              </template>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
          <el-table-column label="关联工单" width="100">
            <template #default="{ row }">
              <span v-if="row.repair_order_id">#{{ row.repair_order_id }}</span>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
        </el-table>

        <el-pagination
          v-if="recordTotal > recordPageSize"
          v-model:current-page="recordPage"
          :page-size="recordPageSize"
          :total="recordTotal"
          layout="total, prev, pager, next"
          style="margin-top: 12px"
          @current-change="loadRecords"
        />
      </el-tab-pane>
    </el-tabs>

    <!-- 计划弹窗 -->
    <el-dialog v-model="planDialog" :title="editingPlanId ? '编辑巡检计划' : '新增巡检计划'" width="540px">
      <el-form label-width="96px">
        <el-form-item label="计划名称" required>
          <el-input v-model="planForm.name" maxlength="100" />
        </el-form-item>
        <el-form-item label="所属小区" required>
          <el-select v-model="planForm.projectId" :disabled="!!editingPlanId" style="width: 100%" @change="onPlanProjectChange">
            <el-option v-for="p in projects" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="巡检目标" required>
          <el-radio-group v-model="planForm.targetMode">
            <el-radio value="device">指定设备</el-radio>
            <el-radio value="area">巡检区域</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="planForm.targetMode === 'device'" label="设备" required>
          <el-select v-model="planForm.deviceId" placeholder="选择设备" style="width: 100%">
            <el-option v-for="d in deviceOptions" :key="d.id" :label="`${d.name}（${d.device_type}）`" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-else label="巡检区域" required>
          <el-input v-model="planForm.area" maxlength="200" placeholder="如 地下车库 / 公共走廊" />
        </el-form-item>
        <el-form-item label="巡检类型" required>
          <el-select v-model="planForm.inspectionType" style="width: 100%">
            <el-option v-for="(label, key) in PLAN_TYPES" :key="key" :label="label" :value="key" />
          </el-select>
        </el-form-item>
        <el-form-item label="负责人">
          <el-input v-model="planForm.ownerName" maxlength="50" />
        </el-form-item>
        <el-form-item label="cron 表达式">
          <el-input v-model="planForm.cronExpr" maxlength="64" placeholder="可选；为空按巡检类型周期" />
        </el-form-item>
        <el-form-item v-if="editingPlanId" label="状态">
          <el-select v-model="planForm.status" style="width: 100%">
              <el-option v-for="opt in planStatusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="planDialog = false">取消</el-button>
        <el-button type="primary" :loading="savingPlan" @click="savePlan">保存</el-button>
      </template>
    </el-dialog>

    <!-- 提交巡检弹窗 -->
    <el-dialog v-model="submitDialog" title="提交巡检记录" width="520px">
      <p v-if="submitTarget" class="hint">
        计划：{{ submitTarget.plan_name }} · 任务周期：{{ submitTarget.period_key }}
      </p>
      <el-form label-width="90px">
        <el-form-item label="巡检结果" required>
          <el-radio-group v-model="submitForm.result">
            <el-radio value="NORMAL">正常</el-radio>
            <el-radio value="ABNORMAL">异常（自动生成维修工单）</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="submitForm.result === 'ABNORMAL'" label="异常描述" required>
          <el-input v-model="submitForm.abnormalDesc" type="textarea" :rows="3" maxlength="500" placeholder="描述异常现象" />
        </el-form-item>
        <el-form-item label="现场图片">
          <el-upload
            action="/api/uploads/image?businessType=INSPECTION"
            name="file"
            list-type="picture-card"
            :headers="uploadHeaders"
            :limit="9"
            accept=".jpg,.jpeg,.png,.webp"
            :on-success="onUploadSuccess"
            :on-remove="onUploadRemove"
          >
            <div class="upload-plus">+</div>
          </el-upload>
          <p class="hint" style="margin-top: 4px">支持 jpg / png / webp，单张 ≤ 2MB（走后端上传校验）</p>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="submitDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="doSubmit">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; margin-bottom: 12px; }
.hint { color: var(--pms-muted); font-size: 12px; margin: 0 0 12px; }
.muted { color: #c0c4cc; }
.upload-plus { font-size: 24px; color: #909399; line-height: 1; }
</style>
