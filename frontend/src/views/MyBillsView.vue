<script setup>
import { onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { myBills, payBill } from '@/api/bill'

const loading = ref(false)
const list = ref([])
const filter = ref('')

const statusText = { PENDING: '待缴费', PARTIAL: '部分缴纳', PAID: '已缴清', OVERDUE: '已逾期', VOID: '已作废' }
const statusType = { PENDING: 'warning', PARTIAL: 'warning', PAID: 'success', OVERDUE: 'danger', VOID: 'info' }

async function load() {
  loading.value = true
  try {
    list.value = await myBills(filter.value || undefined)
  } finally {
    loading.value = false
  }
}

async function pay(row) {
  try {
    await ElMessageBox.confirm(`确认缴纳 ${row.period} 账单 ¥${(row.amountFen / 100).toFixed(2)}？`, '缴费确认')
  } catch {
    return
  }
  await payBill(row.id)
  ElMessage.success('缴费成功')
  load()
}

watch(filter, load)
onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">我的账单</h2>
      <p class="page-subtitle">查看并缴纳本房屋的物业费</p>
    </div>
    <div class="toolbar">
      <el-radio-group v-model="filter">
        <el-radio-button label="">全部</el-radio-button>
        <el-radio-button label="PENDING">待缴费</el-radio-button>
        <el-radio-button label="PAID">已缴清</el-radio-button>
        <el-radio-button label="OVERDUE">已逾期</el-radio-button>
      </el-radio-group>
      <el-button @click="load">刷新</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无账单">
      <el-table-column prop="period" label="账期" width="110" />
      <el-table-column label="金额" width="120">
        <template #default="{ row }">¥{{ (row.amountFen / 100).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column label="已缴" width="120">
        <template #default="{ row }">¥{{ (row.paidFen / 100).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column prop="dueDate" label="到期日" width="130" />
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusType[row.status] || 'info'">{{ statusText[row.status] || row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作">
        <template #default="{ row }">
          <el-button
            v-if="['PENDING', 'PARTIAL', 'OVERDUE'].includes(row.status)"
            type="primary"
            size="small"
            @click="pay(row)"
          >去缴费</el-button>
          <span v-else class="done">已完成</span>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; justify-content: space-between; }
.done { color: #909399; font-size: 13px; }
</style>