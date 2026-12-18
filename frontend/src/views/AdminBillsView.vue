<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { paymentList, confirmPayment, rejectPayment } from '@/api/admin'
import request from '@/api/request'
import { PAYMENT_CHANNEL, PAYMENT_STATUS, label } from '@/utils/labels'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)

const dialog = ref(false)
const current = ref(null)
const reason = ref('')

const statusType = { PENDING: 'warning', SUCCESS: '', COMPLETED: 'success', FAILED: 'danger', CANCELED: 'info' }

const genDialog = ref(false)
const feeItems = ref([])
const genForm = reactive({ period: '', feeItemId: '' })

async function openGenerate() {
  genForm.period = new Date().toISOString().slice(0, 7)
  genForm.feeItemId = ''
  feeItems.value = await request.get('/admin/fee-items')
  genDialog.value = true
}

async function doGenerate() {
  if (!genForm.period || !genForm.feeItemId) {
    ElMessage.warning('请选择账期与费用项')
    return
  }
  const r = await request.post('/admin/bills/generate', {
    period: genForm.period,
    feeItemId: Number(genForm.feeItemId)
  })
  ElMessage.success(`出账完成：新增 ${r.inserted} 张，跳过 ${r.skipped} 张`)
  genDialog.value = false
}

async function load() {
  loading.value = true
  try {
    const data = await paymentList(page.value, pageSize.value)
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}

async function confirm(row) {
  await confirmPayment(row.id)
  ElMessage.success('已确认收款')
  load()
}

function openReject(row) {
  current.value = row
  reason.value = ''
  dialog.value = true
}

async function submitReject() {
  if (!reason.value.trim()) {
    ElMessage.warning('请填写驳回理由')
    return
  }
  await rejectPayment(current.value.id, reason.value)
  ElMessage.success('已驳回')
  dialog.value = false
  load()
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">费用管理</h2>
      <p class="page-subtitle">确认或驳回住户的缴费流水</p>
    </div>

    <div class="toolbar">
      <el-tag type="info" effect="plain" round>共 {{ total }} 笔流水</el-tag>
      <el-button type="primary" @click="openGenerate">批量出账</el-button>
      <el-button @click="load">刷新</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无缴费流水">
      <el-table-column prop="id" label="#" width="70" />
      <el-table-column prop="billId" label="账单" width="90" />
      <el-table-column prop="payerId" label="付款人" width="100" />
      <el-table-column label="金额" width="120">
        <template #default="{ row }">¥{{ ((row.amountFen || 0) / 100).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column label="渠道" width="110"><template #default="{ row }">{{ label(PAYMENT_CHANNEL, row.channel) }}</template></el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusType[row.status] || 'info'">{{ label(PAYMENT_STATUS, row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="创建时间" width="180" />
      <el-table-column label="操作" width="160">
        <template #default="{ row }">
          <template v-if="row.status === 'SUCCESS'">
            <el-button type="primary" link @click="confirm(row)">确认收款</el-button>
            <el-button type="danger" link @click="openReject(row)">驳回</el-button>
          </template>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-if="total > pageSize"
      v-model:current-page="page"
      :page-size="pageSize"
      :total="total"
      layout="prev, pager, next"
      @current-change="load"
    />

    <el-dialog v-model="genDialog" title="批量出账" width="420px">
      <el-form label-width="90px">
        <el-form-item label="账期">
          <el-input v-model="genForm.period" placeholder="YYYY-MM" />
        </el-form-item>
        <el-form-item label="费用项">
          <el-select v-model="genForm.feeItemId" placeholder="选择费用项" style="width: 100%">
            <el-option v-for="f in feeItems" :key="f.id" :label="`${f.name}（¥${(f.unit_price_fen / 100).toFixed(2)}）`" :value="f.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="genDialog = false">取消</el-button>
        <el-button type="primary" @click="doGenerate">生成账单</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="dialog" title="驳回缴费" width="420px">
      <el-input v-model="reason" type="textarea" :rows="3" placeholder="请输入驳回理由" />
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" @click="submitReject">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; justify-content: space-between; align-items: center; }
.muted { color: #c0c4cc; }
</style>