<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/api/request'
import { applyInvoice, myInvoices } from '@/api/invoice'

const STATUS = { PENDING: '待开票', ISSUED: '已开票', CANCELED: '已作废' }
const statusType = { PENDING: 'info', ISSUED: 'success', CANCELED: 'danger' }
const TYPE = { NORMAL: '普票', SPECIAL: '专票' }

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const statusFilter = ref('')

const dialog = ref(false)
const saving = ref(false)
const payments = ref([])
const form = reactive({ paymentId: null, title: '', taxNo: '', invoiceType: 'NORMAL', amountYuan: null })

const selectedPayment = computed(() => payments.value.find((p) => p.id === form.paymentId))

function yuan(fen) {
  return fen == null ? '—' : '¥' + (Number(fen) / 100).toFixed(2)
}

async function load() {
  loading.value = true
  try {
    const data = await myInvoices({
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

async function loadPayments() {
  try {
    const data = await request.get('/payments/my', { params: { page: 1, pageSize: 50, role: 'buyer' } })
    payments.value = (data.list || []).filter((p) => p.status === 'SUCCESS' || p.status === 'COMPLETED')
  } catch {
    payments.value = []
  }
}

function openApply() {
  Object.assign(form, { paymentId: null, title: '', taxNo: '', invoiceType: 'NORMAL', amountYuan: null })
  loadPayments()
  dialog.value = true
}

function onPaymentChange() {
  if (selectedPayment.value) {
    const remain = selectedPayment.value.amountFen
    form.amountYuan = (Number(remain) / 100).toFixed(2)
    if (!form.title) form.title = ''
  }
}

async function submit() {
  if (!form.paymentId || !form.title) {
    ElMessage.warning('请选择缴费记录并填写发票抬头')
    return
  }
  if (form.invoiceType === 'SPECIAL' && !form.taxNo) {
    ElMessage.warning('增值税专用发票必须填写税号')
    return
  }
  saving.value = true
  try {
    await applyInvoice({
      paymentId: form.paymentId,
      title: form.title,
      taxNo: form.taxNo || null,
      invoiceType: form.invoiceType,
      amountFen: form.amountYuan ? Math.round(Number(form.amountYuan) * 100) : null
    })
    ElMessage.success('开票申请已提交，等待物业开票')
    dialog.value = false
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">我的发票</h2>
      <p class="page-subtitle">缴费后可为已成功的缴费申请开票，物业开票后在此查看发票号</p>
    </div>

    <div class="toolbar">
      <el-select v-model="statusFilter" placeholder="全部状态" clearable style="width: 130px" @change="page = 1; load()">
        <el-option label="待开票" value="PENDING" />
        <el-option label="已开票" value="ISSUED" />
        <el-option label="已作废" value="CANCELED" />
      </el-select>
      <el-button @click="load">刷新</el-button>
      <el-button type="primary" style="margin-left: auto" @click="openApply">申请开票</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无发票">
      <el-table-column prop="id" label="发票ID" width="80" />
      <el-table-column prop="title" label="抬头" min-width="140" show-overflow-tooltip />
      <el-table-column label="金额" width="100">
        <template #default="{ row }">{{ yuan(row.amount_fen) }}</template>
      </el-table-column>
      <el-table-column label="类型" width="70">
        <template #default="{ row }">{{ TYPE[row.invoice_type] || row.invoice_type }}</template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="statusType[row.status] || 'info'" size="small">{{ STATUS[row.status] || row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="invoice_no" label="发票号" width="150">
        <template #default="{ row }">{{ row.invoice_no || '—' }}</template>
      </el-table-column>
      <el-table-column prop="issued_at" label="开票时间" width="165">
        <template #default="{ row }">{{ row.issued_at || '—' }}</template>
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

    <el-dialog v-model="dialog" title="申请开票" width="520px">
      <el-form label-width="100px">
        <el-form-item label="缴费记录" required>
          <el-select v-model="form.paymentId" placeholder="选择已缴费成功的记录" style="width: 100%" @change="onPaymentChange">
            <el-option
              v-for="p in payments" :key="p.id"
              :label="`缴费 #${p.id} · ¥${(p.amountFen / 100).toFixed(2)} · ${p.status}`"
              :value="p.id"
            />
          </el-select>
          <p v-if="!payments.length" class="hint" style="margin: 4px 0 0">暂无可开票的已成功缴费记录</p>
        </el-form-item>
        <el-form-item label="发票抬头" required>
          <el-input v-model="form.title" maxlength="100" placeholder="个人姓名或单位名称" />
        </el-form-item>
        <el-form-item label="税号">
          <el-input v-model="form.taxNo" maxlength="30" placeholder="专票必填" />
        </el-form-item>
        <el-form-item label="发票类型">
          <el-radio-group v-model="form.invoiceType">
            <el-radio value="NORMAL">普票</el-radio>
            <el-radio value="SPECIAL">专票</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="开票金额（元）">
          <el-input v-model="form.amountYuan" :placeholder="selectedPayment ? `不超过 ¥${(selectedPayment.amountFen / 100).toFixed(2)}` : '默认等于缴费金额'" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">提交申请</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.hint { color: var(--pms-muted); font-size: 12px; margin: 0; }
</style>
