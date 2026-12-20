<script setup>
import { onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { myBills, payBill } from '@/api/bill'
import ResponsiveTable from '@/components/ResponsiveTable.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusLabel, statusOptions } from '@/config/statusMap'

const loading = ref(false)
const list = ref([])
const filter = ref('')
const billFilters = statusOptions('BILL', 'resident', ['PENDING', 'PARTIAL', 'PAID', 'OVERDUE'])

const columns = [
  { prop: 'period', label: '账期', width: 110, priority: 'high' },
  { prop: 'amountFen', label: '金额', width: 120, priority: 'high', slot: 'amount' },
  { prop: 'paidFen', label: '已缴', width: 120, priority: 'medium', slot: 'paid' },
  { prop: 'dueDate', label: '到期日', width: 130, priority: 'high' },
  { prop: 'status', label: '状态', width: 110, priority: 'high', slot: 'status' }
]

function payable(row) {
  return ['PENDING', 'PARTIAL', 'OVERDUE'].includes(row.status)
}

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
        <el-radio-button v-for="opt in billFilters" :key="opt.value" :label="opt.value">{{ opt.label }}</el-radio-button>
      </el-radio-group>
      <el-button @click="load">刷新</el-button>
    </div>

    <ResponsiveTable
      :columns="columns"
      :data="list"
      :loading="loading"
      row-key="id"
      empty-text="暂无账单"
    >
      <template #amount="{ row }">¥{{ (row.amountFen / 100).toFixed(2) }}</template>
      <template #paid="{ row }">¥{{ (row.paidFen / 100).toFixed(2) }}</template>
      <template #status="{ row }">
        <StatusBadge module="BILL" :status="row.status" size="sm" />
      </template>
      <template #actions="{ row }">
        <el-button
          v-if="payable(row)"
          type="primary"
          size="small"
          @click="pay(row)"
        >去缴费</el-button>
        <span v-else class="done">{{ statusLabel('BILL', row.status, 'resident') }}</span>
      </template>
    </ResponsiveTable>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 960px;
  margin: 0 auto;
}
.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
}
.done { color: var(--pms-color-text-muted); font-size: var(--pms-font-size-12); }

@media (max-width: 767.98px) {
  .page { max-width: none; }
  .toolbar :deep(.el-radio-group) {
    display: flex;
    width: 100%;
    overflow-x: auto;
    padding-bottom: 2px;
  }
  .toolbar :deep(.el-radio-button) { flex: 0 0 auto; }
}
</style>
