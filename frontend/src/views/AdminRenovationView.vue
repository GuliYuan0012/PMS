<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api/request'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusOptions } from '@/config/statusMap'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import {
  listRenovations, createRenovation, updateRenovation, deleteRenovation,
  reviewRenovation, patrolRenovation, renovationPatrols, acceptRenovation, violationRenovation
} from '@/api/renovation'
import EmptyState from '@/components/EmptyState.vue'

const renovationStatusOptions = statusOptions('RENOVATION')
const hasFilters = computed(() => Boolean(filter.status || filter.keyword.trim()))

function clearFilters() {
  filter.status = ''
  filter.keyword = ''
  page.value = 1
  load()
}

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const filter = reactive({ status: '', keyword: '' })
const actingId = ref(null)
const reviewSaving = ref(false)
const acceptSaving = ref(false)
const violationSaving = ref(false)

const houses = ref([])

const dialog = ref(false)
const editingId = ref(null)
const saving = ref(false)
const form = reactive({
  houseId: null, ownerName: '', companyName: '', startDate: '', endDate: '', depositYuan: null
})

const reviewDialog = ref(false)
const reviewTarget = ref(null)
const reviewForm = reactive({ approved: true, remark: '' })

const patrolDialog = ref(false)
const patrolTarget = ref(null)
const patrolList = ref([])
const patrolContent = ref('')
const patrolSaving = ref(false)

const acceptDialog = ref(false)
const acceptTarget = ref(null)
const acceptNote = ref('')

const violationDialog = ref(false)
const violationTarget = ref(null)
const violationDesc = ref('')

function houseLabel(h) {
  return `${h.building_no || ''} ${h.unit_no || ''} 单元 ${h.room_no || ''}`.replace(/\s+/g, ' ').trim()
}

function yuan(fen) {
  return fen == null ? '—' : '¥' + (Number(fen) / 100).toFixed(2)
}

async function loadHouses() {
  try {
    const data = await request.get('/admin/houses', { params: { page: 1, pageSize: 50 } })
    houses.value = data.list || []
  } catch {
    houses.value = []
  }
}

async function load() {
  loading.value = true
  try {
    const data = await listRenovations({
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

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    houseId: houses.value.length ? houses.value[0].id : null,
    ownerName: '', companyName: '', startDate: '', endDate: '', depositYuan: null
  })
  dialog.value = true
}

function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, {
    houseId: row.house_id, ownerName: row.owner_name, companyName: row.company_name || '',
    startDate: String(row.start_date).substring(0, 10), endDate: String(row.end_date).substring(0, 10),
    depositYuan: (Number(row.deposit_fen) / 100).toFixed(2)
  })
  dialog.value = true
}

async function save() {
  if (!form.houseId || !form.ownerName || !form.startDate || !form.endDate) {
    ElMessage.warning('请填写房屋、业主和开完工日期')
    return
  }
  saving.value = true
  try {
    const payload = {
      houseId: form.houseId, ownerName: form.ownerName, companyName: form.companyName || null,
      startDate: form.startDate, endDate: form.endDate,
      depositFen: Math.round(Number(form.depositYuan || 0) * 100)
    }
    if (editingId.value) {
      await updateRenovation(editingId.value, payload)
      ElMessage.success('已更新')
    } else {
      await createRenovation(payload)
      ElMessage.success('备案已提交')
    }
    dialog.value = false
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

function openReview(row) {
  reviewTarget.value = row
  reviewForm.approved = true
  reviewForm.remark = ''
  reviewDialog.value = true
}

async function doReview() {
  if (reviewSaving.value) return
  if (!reviewForm.approved) {
    try {
      await ElMessageBox.confirm(DANGER_CONFIRM.rejectRenovation(reviewTarget.value.id), '驳回确认', { type: 'warning' })
    } catch {
      return
    }
  }
  reviewSaving.value = true
  try {
    await reviewRenovation(reviewTarget.value.id, { approved: reviewForm.approved, remark: reviewForm.remark || null })
    ElMessage.success(reviewForm.approved ? '已通过，房屋标记为装修中' : '已驳回')
    reviewDialog.value = false
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    reviewSaving.value = false
  }
}

async function openPatrol(row) {
  patrolTarget.value = row
  patrolContent.value = ''
  patrolDialog.value = true
  try {
    patrolList.value = await renovationPatrols(row.id)
  } catch {
    patrolList.value = []
  }
}

async function doPatrol() {
  if (!patrolContent.value.trim()) {
    ElMessage.warning('请填写巡查内容')
    return
  }
  patrolSaving.value = true
  try {
    await patrolRenovation(patrolTarget.value.id, { content: patrolContent.value })
    ElMessage.success('巡查记录已添加')
    patrolContent.value = ''
    patrolList.value = await renovationPatrols(patrolTarget.value.id)
  } catch {
    // 拦截器已提示
  } finally {
    patrolSaving.value = false
  }
}

function openAccept(row) {
  acceptTarget.value = row
  acceptNote.value = ''
  acceptDialog.value = true
}

async function doAccept() {
  if (acceptSaving.value) return
  if (!acceptNote.value.trim()) {
    ElMessage.warning('请填写验收记录')
    return
  }
  acceptSaving.value = true
  try {
    const r = await acceptRenovation(acceptTarget.value.id, { acceptanceNote: acceptNote.value })
    const refund = r.refund_payment_id ? `，押金退款流水 #${r.refund_payment_id}` : ''
    ElMessage.success(`验收完成，房屋状态已恢复${refund}`)
    acceptDialog.value = false
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    acceptSaving.value = false
  }
}

function openViolation(row) {
  violationTarget.value = row
  violationDesc.value = ''
  violationDialog.value = true
}

async function doViolation() {
  if (violationSaving.value) return
  if (!violationDesc.value.trim()) {
    ElMessage.warning('请填写违规描述')
    return
  }
  violationSaving.value = true
  try {
    await violationRenovation(violationTarget.value.id, { description: violationDesc.value })
    ElMessage.success('已标记违规并生成异常事件')
    violationDialog.value = false
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    violationSaving.value = false
  }
}

async function remove(row) {
  if (actingId.value) return
  try {
    await ElMessageBox.confirm(DANGER_CONFIRM.deleteRenovation(row.id), '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    actingId.value = row.id
    await deleteRenovation(row.id)
    ElMessage.success('已删除')
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    actingId.value = null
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
      <h2 class="page-title">装修备案</h2>
      <p class="page-subtitle">备案 → 审核（房屋标记装修中）→ 巡查 → 验收（恢复房屋、退押金）→ 违规关联异常事件</p>
    </div>

    <div class="toolbar">
      <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 130px" @change="page = 1; load()">
        <el-option v-for="opt in renovationStatusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>
      <el-input v-model="filter.keyword" placeholder="业主/装修公司/楼栋/房号" clearable style="width: 220px" @keyup.enter="page = 1; load()" />
      <el-button type="primary" @click="page = 1; load()">查询</el-button>
      <el-button type="primary" plain style="margin-left: auto" @click="openCreate">新增备案</el-button>
    </div>

    <el-table v-loading="loading && list.length > 0" :data="list" stripe empty-text="暂无装修备案">
        <template #empty>
          <div v-if="loading" style="padding: 12px 16px"><el-skeleton :rows="5" animated /></div>
          <EmptyState
            v-else
            title="暂无装修备案"
            description="还没有装修备案，可新增备案。"
            :filtered="hasFilters"
            @clear="clearFilters"
          />
        </template>
      <el-table-column prop="id" label="记录ID" width="80" />
      <el-table-column label="房屋" width="130">
        <template #default="{ row }">{{ row.building_no }} {{ row.unit_no }} 单元 {{ row.room_no }}</template>
      </el-table-column>
      <el-table-column prop="owner_name" label="业主" width="90" />
      <el-table-column prop="company_name" label="装修公司" min-width="120" show-overflow-tooltip />
      <el-table-column label="工期" width="200">
        <template #default="{ row }">
          {{ String(row.start_date).substring(0, 10) }} ~ {{ String(row.end_date).substring(0, 10) }}
        </template>
      </el-table-column>
      <el-table-column label="押金" width="110">
        <template #default="{ row }">{{ yuan(row.deposit_fen) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
            <StatusBadge module="RENOVATION" :status="row.status" size="sm" />
        </template>
      </el-table-column>
      <el-table-column label="关联" width="150">
        <template #default="{ row }">
          <span v-if="row.incident_id" class="sub">异常事件 #{{ row.incident_id }}</span>
          <span v-if="row.refund_payment_id" class="sub">退款流水 #{{ row.refund_payment_id }}</span>
          <span v-if="!row.incident_id && !row.refund_payment_id" class="sub">—</span>
        </template>
      </el-table-column>
      <el-table-column label="验收记录" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">{{ row.acceptance_note || '—' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="230" fixed="right">
        <template #default="{ row }">
          <template v-if="row.status === 'REGISTERED'">
            <el-button type="primary" link @click="openReview(row)">审核</el-button>
            <el-button type="primary" link @click="openEdit(row)">编辑</el-button>
            <el-button type="danger" link :loading="actingId === row.id" @click="remove(row)">删除</el-button>
          </template>
          <template v-else-if="row.status === 'CONSTRUCTION'">
            <el-button type="primary" link @click="openPatrol(row)">巡查</el-button>
            <el-button type="success" link @click="openAccept(row)">验收</el-button>
            <el-button type="danger" link @click="openViolation(row)">违规</el-button>
          </template>
          <span v-else class="sub">—</span>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-if="total > pageSize"
      v-model:current-page="page"
      :page-size="pageSize"
      :total="total"
      layout="total, prev, pager, next"
      style="margin-top: 12px"
      @current-change="load"
    />

    <!-- 备案 -->
    <el-dialog v-model="dialog" :title="editingId ? '编辑装修备案' : '新增装修备案'" width="520px">
      <el-form label-width="96px">
        <el-form-item label="房屋" required>
          <el-select v-model="form.houseId" filterable placeholder="选择房屋" style="width: 100%" :disabled="!!editingId">
            <el-option v-for="h in houses" :key="h.id" :label="houseLabel(h)" :value="h.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="业主" required>
          <el-input v-model="form.ownerName" maxlength="50" />
        </el-form-item>
        <el-form-item label="装修公司">
          <el-input v-model="form.companyName" maxlength="100" />
        </el-form-item>
        <el-form-item label="工期" required>
          <el-date-picker v-model="form.startDate" type="date" value-format="YYYY-MM-DD" placeholder="开工" style="width: 46%" />
          <span style="margin: 0 6px">~</span>
          <el-date-picker v-model="form.endDate" type="date" value-format="YYYY-MM-DD" placeholder="完工" style="width: 46%" />
        </el-form-item>
        <el-form-item label="押金（元）">
          <el-input v-model="form.depositYuan" placeholder="如 2000" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <!-- 审核 -->
    <el-dialog v-model="reviewDialog" title="审核装修备案" width="420px">
      <el-form label-width="80px">
        <el-form-item label="审核结果">
          <el-radio-group v-model="reviewForm.approved">
            <el-radio :value="true">通过（施工中）</el-radio>
            <el-radio :value="false">驳回</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="reviewForm.remark" type="textarea" :rows="3" maxlength="500" />
        </el-form-item>
      </el-form>
      <p class="hint">通过后房屋状态标记为「装修中」，验收后自动恢复。</p>
      <template #footer>
        <el-button @click="reviewDialog = false">取消</el-button>
        <el-button type="primary" :loading="reviewSaving" @click="doReview">提交</el-button>
      </template>
    </el-dialog>

    <!-- 巡查 -->
    <el-dialog v-model="patrolDialog" title="施工巡查" width="560px">
      <div class="patrol-form">
        <el-input v-model="patrolContent" type="textarea" :rows="3" maxlength="500" placeholder="填写巡查情况（如：现场围挡、违规施工、噪音时段等）" />
        <el-button type="primary" :loading="patrolSaving" style="margin-top: 8px" @click="doPatrol">添加巡查记录</el-button>
      </div>
      <el-table :data="patrolList" size="small" style="margin-top: 12px" empty-text="暂无巡查记录">
        <el-table-column prop="created_at" label="时间" width="170" />
        <el-table-column prop="inspector_name" label="巡查人" width="90" />
        <el-table-column prop="content" label="巡查内容" />
      </el-table>
      <template #footer>
        <el-button @click="patrolDialog = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 验收 -->
    <el-dialog v-model="acceptDialog" title="装修验收" width="460px">
      <el-form label-width="90px">
        <el-form-item label="验收记录" required>
          <el-input v-model="acceptNote" type="textarea" :rows="4" maxlength="500" placeholder="填写验收结论" />
        </el-form-item>
      </el-form>
      <p class="hint">验收后房屋状态恢复；押金将生成退款流水（走账单/支付模块）。</p>
      <template #footer>
        <el-button @click="acceptDialog = false">取消</el-button>
        <el-button type="primary" :loading="acceptSaving" @click="doAccept">确认验收</el-button>
      </template>
    </el-dialog>

    <!-- 违规 -->
    <el-dialog v-model="violationDialog" title="标记装修违规" width="460px">
      <el-form label-width="90px">
        <el-form-item label="违规描述" required>
          <el-input v-model="violationDesc" type="textarea" :rows="4" maxlength="500" placeholder="如：违规拆改承重墙" />
        </el-form-item>
      </el-form>
      <p class="hint">提交后状态置为「违规」，并自动生成一条异常事件（incident）。</p>
      <template #footer>
        <el-button @click="violationDialog = false">取消</el-button>
        <el-button type="danger" :loading="violationSaving" @click="doViolation">确认违规</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.hint { color: var(--pms-muted); font-size: 12px; margin: 0 0 12px; }
.sub { color: var(--pms-muted); font-size: 12px; display: block; }
</style>
