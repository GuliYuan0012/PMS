<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api/request'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusOptions } from '@/config/statusMap'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import {
  listKeyRecords, overdueKeyRecords, registerKey, updateKey, deleteKey, borrowKey, returnKey
} from '@/api/key'
import EmptyState from '@/components/EmptyState.vue'

const TYPES = { DOOR: '入户', UNIT: '单元门', MAILBOX: '信箱' }
const keyStatusOptions = statusOptions('KEY_RECORD')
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

const houses = ref([])
const overdue = ref([])
const overdueDialog = ref(false)

const dialog = ref(false)
const editingId = ref(null)
const saving = ref(false)
const form = reactive({ houseId: null, keyType: 'DOOR', quantity: 1, keeper: '' })

const borrowDialog = ref(false)
const borrowTarget = ref(null)
const borrowing = ref(false)
const borrowForm = reactive({ borrower: '', quantity: 1, dueAt: '' })

function houseLabel(h) {
  return `${h.building_no || ''} ${h.unit_no || ''} 单元 ${h.room_no || ''}`.replace(/\s+/g, ' ').trim()
}

function isOverdue(row) {
  return row.status === 'LENT' && row.due_at && new Date(row.due_at) < new Date()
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
    const data = await listKeyRecords({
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

async function loadOverdue() {
  try {
    overdue.value = await overdueKeyRecords()
  } catch {
    overdue.value = []
  }
}

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    houseId: houses.value.length ? houses.value[0].id : null,
    keyType: 'DOOR', quantity: 1, keeper: ''
  })
  dialog.value = true
}

function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, {
    houseId: row.house_id, keyType: row.key_type, quantity: row.quantity, keeper: row.keeper || ''
  })
  dialog.value = true
}

async function save() {
  if (!form.houseId || !form.quantity || Number(form.quantity) < 1) {
    ElMessage.warning('请选择房屋，并把数量填写为大于 0 的整数')
    return
  }
  saving.value = true
  try {
    if (editingId.value) {
      await updateKey(editingId.value, {
        keyType: form.keyType, quantity: Number(form.quantity), keeper: form.keeper || null
      })
      ElMessage.success('已更新')
    } else {
      await registerKey({
        houseId: form.houseId, keyType: form.keyType,
        quantity: Number(form.quantity), keeper: form.keeper || null
      })
      ElMessage.success('钥匙已登记')
    }
    dialog.value = false
    await Promise.all([load(), loadOverdue()])
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

function openBorrow(row) {
  borrowTarget.value = row
  borrowForm.borrower = ''
  borrowForm.quantity = 1
  borrowForm.dueAt = ''
  borrowDialog.value = true
}

async function doBorrow() {
  if (!borrowForm.borrower.trim()) {
    ElMessage.warning('请填写借出人姓名')
    return
  }
  if (!borrowForm.quantity || borrowForm.quantity < 1) {
    ElMessage.warning('借出数量要大于 0')
    return
  }
  borrowing.value = true
  try {
    await borrowKey(borrowTarget.value.id, {
      borrower: borrowForm.borrower,
      quantity: Number(borrowForm.quantity),
      dueAt: borrowForm.dueAt || null
    })
    ElMessage.success('已借出')
    borrowDialog.value = false
    await Promise.all([load(), loadOverdue()])
  } catch {
    // 拦截器已提示（可用数量不足等）
  } finally {
    borrowing.value = false
  }
}

async function doReturn(row) {
  if (actingId.value) return
  try {
    await ElMessageBox.confirm(`确认归还钥匙 #${row.id}（当前未还 ${row.quantity - row.available_quantity} 把）？`, '归还确认')
  } catch {
    return
  }
  try {
    actingId.value = row.id
    await returnKey(row.id)
    ElMessage.success('已归还')
    await Promise.all([load(), loadOverdue()])
  } catch {
    // 拦截器已提示
  } finally {
    actingId.value = null
  }
}

async function remove(row) {
  if (actingId.value) return
  try {
    await ElMessageBox.confirm(DANGER_CONFIRM.deleteKey(row.id), '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    actingId.value = row.id
    await deleteKey(row.id)
    ElMessage.success('已删除')
    await Promise.all([load(), loadOverdue()])
  } catch {
    // 错误提示由请求拦截器统一显示（42201 等业务码走集中映射）
  } finally {
    actingId.value = null
  }
}

function openOverdue() {
  overdueDialog.value = true
  loadOverdue()
}

onMounted(async () => {
  await loadHouses()
  await Promise.all([load(), loadOverdue()])
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">钥匙管理</h2>
      <p class="page-subtitle">房屋钥匙登记、借出/归还、按房屋查询、逾期未还提醒</p>
    </div>

    <div class="toolbar">
      <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 130px" @change="page = 1; load()">
        <el-option v-for="opt in keyStatusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>
      <el-input v-model="filter.keyword" placeholder="保管人/借出人/楼栋/房号" clearable style="width: 210px" @keyup.enter="page = 1; load()" />
      <el-button type="primary" @click="page = 1; load()">查询</el-button>
      <el-button style="margin-left: auto" @click="openOverdue">逾期未还 {{ overdue.length }}</el-button>
      <el-button type="primary" plain @click="openCreate">登记钥匙</el-button>
    </div>

    <el-alert
      v-if="overdue.length"
      type="error" :closable="false" show-icon style="cursor: pointer"
      :title="`有 ${overdue.length} 条钥匙借出已逾期未还，请及时催还`"
      @click="openOverdue"
    />

    <el-table v-loading="loading && list.length > 0" :data="list" stripe empty-text="暂无钥匙记录">
        <template #empty>
          <div v-if="loading" style="padding: 12px 16px"><el-skeleton :rows="5" animated /></div>
          <EmptyState
            v-else
            title="暂无钥匙记录"
            description="还没有钥匙登记记录，可先登记钥匙。"
            :filtered="hasFilters"
            @clear="clearFilters"
          />
        </template>
      <el-table-column prop="id" label="记录ID" width="80" />
      <el-table-column label="房屋" width="130">
        <template #default="{ row }">{{ row.building_no }} {{ row.unit_no }} 单元 {{ row.room_no }}</template>
      </el-table-column>
      <el-table-column label="类型" width="80">
        <template #default="{ row }">{{ TYPES[row.key_type] || row.key_type }}</template>
      </el-table-column>
      <el-table-column label="数量（可用/总）" width="120">
        <template #default="{ row }">{{ row.available_quantity }} / {{ row.quantity }}</template>
      </el-table-column>
      <el-table-column prop="keeper" label="保管人" width="90" />
      <el-table-column prop="borrower" label="借出人" width="100" />
      <el-table-column prop="borrowed_at" label="借出时间" width="165" />
      <el-table-column label="应还时间" width="165">
        <template #default="{ row }">
          <span :class="{ danger: isOverdue(row) }">{{ row.due_at || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="returned_at" label="归还时间" width="165" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag v-if="isOverdue(row)" type="danger" size="small">已逾期</el-tag>
          <StatusBadge v-else module="KEY_RECORD" :status="row.status" size="sm" />
        </template>
      </el-table-column>
      <el-table-column label="操作" width="200" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.available_quantity > 0" type="primary" link @click="openBorrow(row)">借出</el-button>
          <el-button v-if="row.status === 'LENT'" type="success" link :loading="actingId === row.id" @click="doReturn(row)">归还</el-button>
          <el-button v-if="row.status === 'IN_STOCK'" type="primary" link @click="openEdit(row)">编辑</el-button>
          <el-button v-if="row.status === 'IN_STOCK'" type="danger" link :loading="actingId === row.id" @click="remove(row)">删除</el-button>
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

    <!-- 登记/编辑 -->
    <el-dialog v-model="dialog" :title="editingId ? '编辑钥匙登记' : '登记钥匙'" width="480px">
      <el-form label-width="90px">
        <el-form-item label="房屋" required>
          <el-select v-model="form.houseId" filterable placeholder="选择房屋" style="width: 100%" :disabled="!!editingId">
            <el-option v-for="h in houses" :key="h.id" :label="houseLabel(h)" :value="h.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="钥匙类型" required>
          <el-select v-model="form.keyType" style="width: 100%">
            <el-option v-for="(label, key) in TYPES" :key="key" :label="label" :value="key" />
          </el-select>
        </el-form-item>
        <el-form-item label="数量" required>
          <el-input-number v-model="form.quantity" :min="1" :max="99" />
        </el-form-item>
        <el-form-item label="保管人">
          <el-input v-model="form.keeper" maxlength="50" placeholder="如 物业前台" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <!-- 借出 -->
    <el-dialog v-model="borrowDialog" title="借出钥匙" width="440px">
      <p v-if="borrowTarget" class="hint">
        记录 #{{ borrowTarget.id }} · 当前可用 {{ borrowTarget.available_quantity }} 把
      </p>
      <el-form label-width="90px">
        <el-form-item label="借出人" required>
          <el-input v-model="borrowForm.borrower" maxlength="50" placeholder="如 维修工张师傅" />
        </el-form-item>
        <el-form-item label="借出数量" required>
          <el-input-number v-model="borrowForm.quantity" :min="1" :max="borrowTarget ? borrowTarget.available_quantity : 1" />
        </el-form-item>
        <el-form-item label="应还时间">
          <el-date-picker
            v-model="borrowForm.dueAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="不填默认借出后 3 天" style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="borrowDialog = false">取消</el-button>
        <el-button type="primary" :loading="borrowing" @click="doBorrow">确认借出</el-button>
      </template>
    </el-dialog>

    <!-- 逾期提醒 -->
    <el-dialog v-model="overdueDialog" title="逾期未还钥匙" width="680px">
      <el-table :data="overdue" size="small" empty-text="暂无逾期记录">
        <el-table-column prop="id" label="记录ID" width="70" />
        <el-table-column label="房屋" min-width="120">
          <template #default="{ row }">{{ row.building_no }} {{ row.room_no }}</template>
        </el-table-column>
        <el-table-column label="类型" width="70">
          <template #default="{ row }">{{ TYPES[row.key_type] }}</template>
        </el-table-column>
        <el-table-column prop="borrower" label="借出人" width="100" />
        <el-table-column label="未还" width="60">
          <template #default="{ row }">{{ row.quantity - row.available_quantity }}</template>
        </el-table-column>
        <el-table-column prop="due_at" label="应还时间" width="165" />
      </el-table>
      <template #footer>
        <el-button @click="overdueDialog = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.hint { color: var(--pms-muted); font-size: 12px; margin: 0 0 12px; }
.danger { color: #f56c6c; font-weight: 600; }
</style>
