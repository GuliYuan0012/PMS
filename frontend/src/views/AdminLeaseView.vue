<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request, { TOKEN_KEY } from '@/api/request'
import {
  listLeaseContracts, expiringLeaseContracts, createLeaseContract, updateLeaseContract,
  terminateLeaseContract, generateLeaseBills, deleteLeaseContract
} from '@/api/lease'

const STATUS = { ACTIVE: '生效中', EXPIRED: '已到期', TERMINATED: '已终止' }
const statusType = { ACTIVE: 'success', EXPIRED: 'warning', TERMINATED: 'info' }
const CYCLE = { MONTHLY: '月付', QUARTERLY: '季付', YEARLY: '年付' }

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const filter = reactive({ status: '', keyword: '' })

const houses = ref([])
const residents = ref([])
const expiring = ref([])
const expiringDialog = ref(false)

const dialog = ref(false)
const editingId = ref(null)
const saving = ref(false)
const form = reactive({
  lessorName: '', houseId: null, lesseeResidentId: null, startDate: '', endDate: '',
  rentYuan: null, depositYuan: null, payCycle: 'MONTHLY', attachments: []
})
const uploadList = ref([])

const token = computed(() => localStorage.getItem(TOKEN_KEY) || '')
const uploadHeaders = computed(() => ({ Authorization: `Bearer ${token.value}` }))

function yuan(fen) {
  return fen == null ? '—' : '¥' + (Number(fen) / 100).toFixed(2)
}

function daysLeft(date) {
  const d = new Date(String(date).substring(0, 10) + 'T00:00:00')
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return Math.round((d - today) / 86400000)
}

async function loadHouses() {
  try {
    const data = await request.get('/admin/houses', { params: { page: 1, pageSize: 50 } })
    houses.value = data.list || []
  } catch {
    houses.value = []
  }
}

async function loadResidents(houseId) {
  if (!houseId) {
    residents.value = []
    return
  }
  try {
    residents.value = await request.get(`/admin/houses/${houseId}/residents`)
  } catch {
    residents.value = []
  }
}

function houseLabel(h) {
  return `${h.building_no || ''} ${h.unit_no || ''} 单元 ${h.room_no || ''}`.replace(/\s+/g, ' ').trim()
}

async function load() {
  loading.value = true
  try {
    const data = await listLeaseContracts({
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

async function loadExpiring() {
  try {
    expiring.value = await expiringLeaseContracts({ days: 30 })
  } catch {
    expiring.value = []
  }
}

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    lessorName: '', houseId: null, lesseeResidentId: null, startDate: '', endDate: '',
    rentYuan: null, depositYuan: null, payCycle: 'MONTHLY', attachments: []
  })
  residents.value = []
  uploadList.value = []
  dialog.value = true
}

function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, {
    lessorName: row.lessor_name,
    houseId: row.house_id,
    lesseeResidentId: row.lessee_resident_id,
    startDate: row.start_date ? String(row.start_date).substring(0, 10) : '',
    endDate: row.end_date ? String(row.end_date).substring(0, 10) : '',
    rentYuan: (Number(row.rent_fen) / 100).toFixed(2),
    depositYuan: (Number(row.deposit_fen) / 100).toFixed(2),
    payCycle: row.pay_cycle,
    attachments: row.attachment_urls ? String(row.attachment_urls).split(',').filter(Boolean) : []
  })
  uploadList.value = form.attachments.map((url, i) => ({ name: `附件${i + 1}`, url, status: 'success' }))
  loadResidents(row.house_id)
  dialog.value = true
}

function onHouseChange() {
  form.lesseeResidentId = null
  loadResidents(form.houseId)
}

function onUploadSuccess(resp) {
  if (resp && resp.code === 0 && resp.data && resp.data.url) {
    form.attachments.push(resp.data.url)
  } else {
    ElMessage.error((resp && resp.message) || '附件上传失败')
  }
}

function onUploadRemove(file) {
  const url = file.response && file.response.data ? file.response.data.url : file.url
  if (url) form.attachments = form.attachments.filter((x) => x !== url)
}

async function save() {
  if (!form.lessorName || !form.houseId || !form.lesseeResidentId || !form.startDate || !form.endDate) {
    ElMessage.warning('请填写出租人、房屋、承租人、租期')
    return
  }
  if (!form.rentYuan || Number(form.rentYuan) <= 0) {
    ElMessage.warning('租金必须大于 0')
    return
  }
  saving.value = true
  try {
    const payload = {
      lessorName: form.lessorName,
      houseId: form.houseId,
      lesseeResidentId: form.lesseeResidentId,
      startDate: form.startDate,
      endDate: form.endDate,
      rentFen: Math.round(Number(form.rentYuan) * 100),
      depositFen: Math.round(Number(form.depositYuan || 0) * 100),
      payCycle: form.payCycle,
      attachments: form.attachments
    }
    if (editingId.value) {
      await updateLeaseContract(editingId.value, payload)
      ElMessage.success('合同已更新')
    } else {
      await createLeaseContract(payload)
      ElMessage.success('合同已创建')
    }
    dialog.value = false
    await Promise.all([load(), loadExpiring()])
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

async function terminate(row) {
  try {
    await ElMessageBox.confirm(`确认终止合同 #${row.id}？终止后房屋将释放为「空置」。`, '终止确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await terminateLeaseContract(row.id)
    ElMessage.success('合同已终止，房屋已释放')
    await Promise.all([load(), loadExpiring()])
  } catch {
    // 拦截器已提示
  }
}

async function bill(row) {
  try {
    await ElMessageBox.confirm(`按合同周期生成租金账单（金额 ${yuan(row.rent_fen)}/期，已存在的账期会跳过）？`, '生成租金账单')
  } catch {
    return
  }
  try {
    const r = await generateLeaseBills(row.id)
    ElMessage.success(`生成完成：新建 ${r.created} 张，跳过 ${r.skipped} 张`)
  } catch {
    // 拦截器已提示
  }
}

async function remove(row) {
  try {
    await ElMessageBox.confirm(`确认删除合同 #${row.id}？（仅非生效合同可删除）`, '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteLeaseContract(row.id)
    ElMessage.success('已删除')
    await Promise.all([load(), loadExpiring()])
  } catch {
    // 拦截器已提示
  }
}

function openExpiring() {
  expiringDialog.value = true
  loadExpiring()
}

onMounted(async () => {
  await loadHouses()
  await Promise.all([load(), loadExpiring()])
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">租赁合同</h2>
      <p class="page-subtitle">出租人 / 承租人 / 租期 / 租金押金 / 付款周期；到期前 30 天提醒；终止后释放房屋</p>
    </div>

    <div class="toolbar">
      <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 130px" @change="page = 1; load()">
        <el-option label="生效中" value="ACTIVE" />
        <el-option label="已到期" value="EXPIRED" />
        <el-option label="已终止" value="TERMINATED" />
      </el-select>
      <el-input v-model="filter.keyword" placeholder="出租人/承租人/手机号/房号" clearable style="width: 220px" @keyup.enter="page = 1; load()" />
      <el-button type="primary" @click="page = 1; load()">查询</el-button>
      <el-button style="margin-left: auto" @click="openExpiring">到期提醒 {{ expiring.length }}</el-button>
      <el-button type="primary" plain @click="openCreate">新增合同</el-button>
    </div>

    <el-alert
      v-if="expiring.length"
      type="warning" :closable="false" show-icon style="cursor: pointer"
      :title="`有 ${expiring.length} 份合同将在 30 天内到期，请及时续签或终止`"
      @click="openExpiring"
    />

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无租赁合同">
      <el-table-column prop="id" label="合同ID" width="80" />
      <el-table-column label="房屋" width="140">
        <template #default="{ row }">{{ row.building_no }} {{ row.unit_no }} 单元 {{ row.room_no }}</template>
      </el-table-column>
      <el-table-column prop="lessor_name" label="出租人" width="100" />
      <el-table-column label="承租人" width="120">
        <template #default="{ row }">
          {{ row.lessee_name || '—' }}
          <div class="sub">{{ row.lessee_phone || '' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="租期" width="200">
        <template #default="{ row }">
          {{ String(row.start_date).substring(0, 10) }} ~ {{ String(row.end_date).substring(0, 10) }}
        </template>
      </el-table-column>
      <el-table-column label="租金 / 押金" width="160">
        <template #default="{ row }">
          {{ yuan(row.rent_fen) }}
          <div class="sub">押金 {{ yuan(row.deposit_fen) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="周期" width="70">
        <template #default="{ row }">{{ CYCLE[row.pay_cycle] || row.pay_cycle }}</template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="statusType[row.status] || 'info'" size="small">{{ STATUS[row.status] || row.status }}</el-tag>
          <div v-if="row.status === 'ACTIVE' && daysLeft(row.end_date) <= 30" class="sub danger">
            剩 {{ daysLeft(row.end_date) }} 天
          </div>
        </template>
      </el-table-column>
      <el-table-column label="附件" width="130">
        <template #default="{ row }">
          <template v-if="row.attachment_urls">
            <el-image
              v-for="(img, i) in String(row.attachment_urls).split(',')"
              :key="i" :src="img" :preview-src-list="String(row.attachment_urls).split(',')" :initial-index="i"
              style="width: 32px; height: 32px; margin-right: 4px; border-radius: 4px" fit="cover"
            />
          </template>
          <span v-else class="sub">—</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="240" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.status === 'ACTIVE'" type="primary" link @click="openEdit(row)">编辑</el-button>
          <el-button v-if="row.status === 'ACTIVE'" type="success" link @click="bill(row)">生成账单</el-button>
          <el-button v-if="row.status === 'ACTIVE'" type="warning" link @click="terminate(row)">终止</el-button>
          <el-button v-if="row.status !== 'ACTIVE'" type="danger" link @click="remove(row)">删除</el-button>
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

    <!-- 编辑/新增合同 -->
    <el-dialog v-model="dialog" :title="editingId ? '编辑租赁合同' : '新增租赁合同'" width="560px">
      <el-form label-width="90px">
        <el-form-item label="房屋" required>
          <el-select v-model="form.houseId" filterable placeholder="选择房屋" style="width: 100%" :disabled="!!editingId" @change="onHouseChange">
            <el-option v-for="h in houses" :key="h.id" :label="houseLabel(h)" :value="h.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="出租人" required>
          <el-input v-model="form.lessorName" maxlength="50" />
        </el-form-item>
        <el-form-item label="承租人" required>
          <el-select v-model="form.lesseeResidentId" placeholder="先选房屋，再选该房屋的住户" style="width: 100%">
            <el-option v-for="r in residents" :key="r.id" :label="`${r.real_name || '住户' + r.id}（${r.phone || ''}）`" :value="r.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="租期" required>
          <el-date-picker v-model="form.startDate" type="date" value-format="YYYY-MM-DD" placeholder="开始" style="width: 46%" />
          <span style="margin: 0 6px">~</span>
          <el-date-picker v-model="form.endDate" type="date" value-format="YYYY-MM-DD" placeholder="结束" style="width: 46%" />
        </el-form-item>
        <el-form-item label="租金（元/期）" required>
          <el-input v-model="form.rentYuan" placeholder="如 3000" />
          <p class="sub" style="margin: 4px 0 0">保存时按元转分（×100）</p>
        </el-form-item>
        <el-form-item label="押金（元）">
          <el-input v-model="form.depositYuan" placeholder="如 3000" />
        </el-form-item>
        <el-form-item label="付款周期" required>
          <el-select v-model="form.payCycle" style="width: 100%">
            <el-option label="月付" value="MONTHLY" />
            <el-option label="季付" value="QUARTERLY" />
            <el-option label="年付" value="YEARLY" />
          </el-select>
        </el-form-item>
        <el-form-item label="附件">
          <el-upload
            action="/api/uploads/image?businessType=LEASE"
            name="file"
            list-type="picture-card"
            :headers="uploadHeaders"
            :limit="9"
            accept=".jpg,.jpeg,.png,.webp"
            :on-success="onUploadSuccess"
            :on-remove="onUploadRemove"
            :file-list="uploadList"
          >
            <div class="upload-plus">+</div>
          </el-upload>
          <p class="sub" style="margin: 4px 0 0">图片走现有上传校验（jpg/png/webp，≤2MB）</p>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <!-- 到期提醒 -->
    <el-dialog v-model="expiringDialog" title="到期提醒（30 天内）" width="640px">
      <el-table :data="expiring" size="small" empty-text="暂无临近到期合同">
        <el-table-column prop="id" label="合同ID" width="80" />
        <el-table-column label="房屋" min-width="120">
          <template #default="{ row }">{{ row.building_no }} {{ row.room_no }}</template>
        </el-table-column>
        <el-table-column prop="lessee_name" label="承租人" width="100" />
        <el-table-column label="到期日" width="110">
          <template #default="{ row }">{{ String(row.end_date).substring(0, 10) }}</template>
        </el-table-column>
        <el-table-column label="剩余" width="80">
          <template #default="{ row }">
            <el-tag type="warning" size="small">{{ daysLeft(row.end_date) }} 天</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="lessee_phone" label="联系电话" width="130" />
      </el-table>
      <template #footer>
        <el-button @click="expiringDialog = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.sub { color: var(--pms-muted); font-size: 12px; }
.danger { color: #f56c6c; }
.upload-plus { font-size: 24px; color: #909399; line-height: 1; }
</style>
