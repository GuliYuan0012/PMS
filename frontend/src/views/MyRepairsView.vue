<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listRepairOrders, createRepairOrder, cancelRepairOrder } from '@/api/repair'

const loading = ref(false)
const list = ref([])
const dialog = ref(false)
const form = reactive({ houseId: 1, category: 'WATER', urgency: 'NORMAL', description: '' })

const statusText = {
  PENDING: '待受理', ASSIGNED: '已派单', ACCEPTED: '已接单', IN_PROGRESS: '处理中',
  PENDING_ACCEPT: '待验收', COMPLETED: '已完成', CANCELED: '已撤销', INVALIDATED: '已作废'
}
const statusType = {
  PENDING: 'warning', ASSIGNED: '', IN_PROGRESS: '', COMPLETED: 'success', CANCELED: 'info'
}

async function load() {
  loading.value = true
  try {
    const data = await listRepairOrders({ page: 1, pageSize: 50, sort: 'latest' })
    list.value = data.list
  } finally {
    loading.value = false
  }
}

async function submit() {
  if (!form.description.trim()) {
    ElMessage.warning('请填写问题描述')
    return
  }
  await createRepairOrder({ ...form, houseId: Number(form.houseId) })
  ElMessage.success('报修已提交')
  dialog.value = false
  form.description = ''
  load()
}

async function cancel(row) {
  try {
    await ElMessageBox.confirm('确认撤销这条报修？', '撤销确认')
  } catch {
    return
  }
  await cancelRepairOrder(row.id)
  ElMessage.success('已撤销')
  load()
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">我的报修</h2>
      <p class="page-subtitle">提交报修并跟踪处理进度</p>
    </div>
    <div class="toolbar">
      <el-button type="primary" @click="dialog = true">新建报修</el-button>
      <el-button @click="load">刷新</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无报修">
      <el-table-column prop="category" label="类别" width="110" />
      <el-table-column prop="description" label="描述" show-overflow-tooltip />
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusType[row.status] || 'info'">{{ statusText[row.status] || row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="卖家等级" width="110">
        <template #default="{ row }">
          <el-tag v-if="row.sellerLevel" effect="dark" round size="small">{{ row.sellerLevel }}</el-tag>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="提交时间" width="180" />
      <el-table-column label="操作" width="110">
        <template #default="{ row }">
          <el-button v-if="row.status === 'PENDING'" type="danger" link @click="cancel(row)">撤销</el-button>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialog" title="新建报修" width="460px">
      <el-form label-width="80px">
        <el-form-item label="房屋ID">
          <el-input v-model="form.houseId" placeholder="如 1" />
        </el-form-item>
        <el-form-item label="类别">
          <el-select v-model="form.category">
            <el-option label="水暖" value="WATER" />
            <el-option label="电气" value="ELECTRIC" />
            <el-option label="门窗" value="DOOR" />
            <el-option label="其他" value="OTHER" />
          </el-select>
        </el-form-item>
        <el-form-item label="紧急程度">
          <el-select v-model="form.urgency">
            <el-option label="普通" value="NORMAL" />
            <el-option label="紧急" value="URGENT" />
            <el-option label="特急" value="EMERGENCY" />
          </el-select>
        </el-form-item>
        <el-form-item label="问题描述">
          <el-input v-model="form.description" type="textarea" :rows="3" placeholder="请描述具体问题" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" @click="submit">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; justify-content: space-between; }
.muted { color: #c0c4cc; }
</style>