<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { pendingOrders, approveOrder, rejectOrder } from '@/api/admin'
import { ORDER_CATEGORY, ORDER_URGENCY, label } from '@/utils/labels'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)

const dialog = ref(false)
const current = ref(null)
const form = reactive({ assigneeId: '', reason: '' })
const mode = ref('approve')

async function load() {
  loading.value = true
  try {
    const data = await pendingOrders(page.value, pageSize.value)
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function open(row, type) {
  current.value = row
  mode.value = type
  form.assigneeId = ''
  form.reason = ''
  dialog.value = true
}

async function submit() {
  if (mode.value === 'approve') {
    await approveOrder(current.value.id, form.assigneeId ? Number(form.assigneeId) : undefined)
    ElMessage.success('已审核通过并派单')
  } else {
    if (!form.reason.trim()) {
      ElMessage.warning('请填写驳回理由')
      return
    }
    await rejectOrder(current.value.id, form.reason)
    ElMessage.success('已驳回')
  }
  dialog.value = false
  load()
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">工单管理</h2>
      <p class="page-subtitle">审核住户报修并派单给维修工</p>
    </div>

    <div class="toolbar">
      <el-tag type="warning" effect="plain" round>待受理 {{ total }} 条</el-tag>
      <el-button @click="load">刷新</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无待受理工单">
      <el-table-column prop="id" label="#" width="70" />
      <el-table-column prop="houseId" label="房屋" width="90" />
      <el-table-column label="类别" width="110"><template #default="{ row }">{{ label(ORDER_CATEGORY, row.category) }}</template></el-table-column>
      <el-table-column prop="description" label="描述" show-overflow-tooltip />
      <el-table-column prop="urgency" label="紧急度" width="110">
        <template #default="{ row }">
          <el-tag :type="row.urgency === 'EMERGENCY' ? 'danger' : row.urgency === 'URGENT' ? 'warning' : 'info'" size="small">
            {{ label(ORDER_URGENCY, row.urgency) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="提交时间" width="180" />
      <el-table-column label="操作" width="170">
        <template #default="{ row }">
          <el-button type="primary" link @click="open(row, 'approve')">通过派单</el-button>
          <el-button type="danger" link @click="open(row, 'reject')">驳回</el-button>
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

    <el-dialog v-model="dialog" :title="mode === 'approve' ? '审核通过并派单' : '驳回工单'" width="440px">
      <el-form label-width="90px">
        <template v-if="mode === 'approve'">
          <el-form-item label="维修工ID">
            <el-input v-model="form.assigneeId" placeholder="留空则指派给自己" />
          </el-form-item>
        </template>
        <template v-else>
          <el-form-item label="驳回理由">
            <el-input v-model="form.reason" type="textarea" :rows="3" placeholder="如：信息不完整，请补充照片" />
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" @click="submit">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; justify-content: space-between; align-items: center; }
</style>