<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { paymentList, confirmPayment, rejectPayment } from '@/api/admin'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)

const dialog = ref(false)
const current = ref(null)
const reason = ref('')

const statusType = { PENDING: 'warning', SUCCESS: '', COMPLETED: 'success', FAILED: 'danger', CANCELED: 'info' }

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
      <el-button @click="load">刷新</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无缴费流水">
      <el-table-column prop="id" label="#" width="70" />
      <el-table-column prop="billId" label="账单" width="90" />
      <el-table-column prop="payerId" label="付款人" width="100" />
      <el-table-column label="金额" width="120">
        <template #default="{ row }">¥{{ ((row.amountFen || 0) / 100).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column prop="channel" label="渠道" width="110" />
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusType[row.status] || 'info'">{{ row.status }}</el-tag>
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