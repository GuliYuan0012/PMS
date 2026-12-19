<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminInvoices, issueInvoice, cancelInvoice } from '@/api/invoice'

const STATUS = { PENDING: '待开票', ISSUED: '已开票', CANCELED: '已作废' }
const statusType = { PENDING: 'info', ISSUED: 'success', CANCELED: 'danger' }
const TYPE = { NORMAL: '普票', SPECIAL: '专票' }

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const filter = reactive({ status: '', keyword: '' })

function yuan(fen) {
  return fen == null ? '—' : '¥' + (Number(fen) / 100).toFixed(2)
}

async function load() {
  loading.value = true
  try {
    const data = await adminInvoices({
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

async function issue(row) {
  let invoiceNo
  try {
    const res = await ElMessageBox.prompt(`为「${row.title}」开具发票（金额 ${yuan(row.amount_fen)}）`, '开具发票', {
      inputPlaceholder: '填写发票号，如 FP-2026-0001',
      inputValidator: (v) => (v && v.trim() ? true : '发票号不能为空')
    })
    invoiceNo = res.value
  } catch {
    return
  }
  try {
    await issueInvoice(row.id, invoiceNo.trim())
    ElMessage.success('已开票')
    await load()
  } catch {
    // 拦截器已提示（发票号重复等）
  }
}

async function cancel(row) {
  let remark
  try {
    const res = await ElMessageBox.prompt(`确认作废发票 #${row.id}（${row.title}）？作废后该缴费可重新申请开票`, '作废发票', {
      inputPlaceholder: '作废原因（可选）',
      type: 'warning'
    })
    remark = res.value
  } catch {
    return
  }
  try {
    await cancelInvoice(row.id, remark || null)
    ElMessage.success('已作废')
    await load()
  } catch {
    // 拦截器已提示
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">发票管理</h2>
      <p class="page-subtitle">住户缴费后申请开票；可按业主/状态查询，管理端开具或作废</p>
    </div>

    <div class="toolbar">
      <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 130px" @change="page = 1; load()">
        <el-option label="待开票" value="PENDING" />
        <el-option label="已开票" value="ISSUED" />
        <el-option label="已作废" value="CANCELED" />
      </el-select>
      <el-input v-model="filter.keyword" placeholder="业主/抬头/税号/发票号/手机" clearable style="width: 230px" @keyup.enter="page = 1; load()" />
      <el-button type="primary" @click="page = 1; load()">查询</el-button>
      <el-button @click="filter.status = ''; filter.keyword = ''; page = 1; load()">重置</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无发票">
      <el-table-column prop="id" label="发票ID" width="80" />
      <el-table-column prop="payment_id" label="缴费ID" width="80" />
      <el-table-column prop="owner_name" label="业主" width="100" />
      <el-table-column label="房屋" width="120">
        <template #default="{ row }">{{ row.building_no }} {{ row.room_no }}</template>
      </el-table-column>
      <el-table-column prop="title" label="发票抬头" min-width="130" show-overflow-tooltip />
      <el-table-column prop="tax_no" label="税号" width="160" show-overflow-tooltip>
        <template #default="{ row }">{{ row.tax_no || '—' }}</template>
      </el-table-column>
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
      <el-table-column label="开票时间" width="165">
        <template #default="{ row }">{{ row.issued_at || '—' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.status === 'PENDING'" type="primary" link @click="issue(row)">开票</el-button>
          <el-button v-if="row.status !== 'CANCELED'" type="danger" link @click="cancel(row)">作废</el-button>
          <span v-if="row.status === 'CANCELED'" class="sub">—</span>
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
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.sub { color: var(--pms-muted); font-size: 12px; }
</style>
