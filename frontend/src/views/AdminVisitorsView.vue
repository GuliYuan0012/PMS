<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminVisitors, approveVisitor, rejectVisitor, verifyVisitor } from '@/api/visitor'

const VISIT_STATUS = {
  REGISTERED: '待审核', APPROVED: '已通过', ENTERED: '已到访',
  LEFT: '已离开', EXPIRED: '已过期', REJECTED: '已拒绝'
}
const statusType = {
  REGISTERED: 'info', APPROVED: 'success', ENTERED: 'success',
  LEFT: '', EXPIRED: 'warning', REJECTED: 'danger'
}

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const filter = reactive({ status: 'REGISTERED', keyword: '' })

const verifyDialog = ref(false)
const verifyCode = ref('')
const verifyResult = ref(null)
const verifying = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await adminVisitors({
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

async function approve(row) {
  try {
    await ElMessageBox.confirm(`审核通过访客「${row.visitor_name}」的预约？`, '审核确认')
  } catch {
    return
  }
  try {
    await approveVisitor(row.id)
    ElMessage.success('已通过')
    await load()
  } catch {
    // 拦截器提示
  }
}

async function reject(row) {
  try {
    await ElMessageBox.confirm(`拒绝访客「${row.visitor_name}」的预约？`, '审核确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await rejectVisitor(row.id)
    ElMessage.success('已拒绝')
    await load()
  } catch {
    // 拦截器提示
  }
}

function openVerify() {
  verifyCode.value = ''
  verifyResult.value = null
  verifyDialog.value = true
}

async function doVerify() {
  if (!/^\d{6}$/.test(verifyCode.value)) {
    ElMessage.warning('请输入 6 位数字预约码')
    return
  }
  verifying.value = true
  verifyResult.value = null
  try {
    verifyResult.value = await verifyVisitor(verifyCode.value)
    ElMessage.success('核验通过，已标记到访')
    await load()
  } catch {
    // 拦截器已提示原因（未审核 / 已过期 / 已核验等）
  } finally {
    verifying.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">访客管理</h2>
      <p class="page-subtitle">审核业主提交的访客预约；门岗按预约码核验放行</p>
    </div>

    <div class="toolbar">
      <el-input v-model="filter.keyword" placeholder="访客姓名 / 手机号 / 预约码" clearable style="width: 240px" @keyup.enter="page = 1; load()" />
      <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 140px" @change="page = 1; load()">
        <el-option label="待审核" value="REGISTERED" />
        <el-option label="已通过" value="APPROVED" />
        <el-option label="已到访" value="ENTERED" />
        <el-option label="已过期" value="EXPIRED" />
        <el-option label="已拒绝" value="REJECTED" />
      </el-select>
      <el-button type="primary" @click="page = 1; load()">查询</el-button>
      <el-button @click="filter.keyword = ''; filter.status = ''; page = 1; load()">重置</el-button>
      <el-button type="success" style="margin-left: auto" @click="openVerify">核验预约码</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无访客预约">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="visitor_name" label="访客" width="100" />
      <el-table-column prop="visitor_phone" label="手机号" width="130" />
      <el-table-column label="被访房屋" width="150">
        <template #default="{ row }">{{ row.building_no }} {{ row.room_no }}</template>
      </el-table-column>
      <el-table-column prop="owner_name" label="业主" width="100" />
      <el-table-column prop="visit_at" label="来访时间" width="170" />
      <el-table-column label="预约码" width="100">
        <template #default="{ row }"><b>{{ row.pass_code }}</b></template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="statusType[row.status] || 'info'">{{ VISIT_STATUS[row.status] || row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <template v-if="row.status === 'REGISTERED'">
            <el-button type="success" link @click="approve(row)">通过</el-button>
            <el-button type="danger" link @click="reject(row)">拒绝</el-button>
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
      layout="total, prev, pager, next"
      @current-change="load"
    />

    <el-dialog v-model="verifyDialog" title="门岗核验预约码" width="420px">
      <el-form label-width="80px">
        <el-form-item label="预约码">
          <el-input v-model="verifyCode" maxlength="6" placeholder="6 位数字" @keyup.enter="doVerify" />
        </el-form-item>
      </el-form>
      <el-alert
        v-if="verifyResult"
        type="success"
        :closable="false"
        show-icon
        :title="`核验成功：${verifyResult.visitor_name} → ${verifyResult.building_no} ${verifyResult.room_no}`"
      />
      <template #footer>
        <el-button @click="verifyDialog = false">关闭</el-button>
        <el-button type="primary" :loading="verifying" @click="doVerify">核验并标记到访</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.muted { color: #c0c4cc; }
</style>
