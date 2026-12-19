<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { listLoginLogs, downloadLoginLogs } from '@/api/loginlog'

const RESULT = { SUCCESS: '成功', FAIL: '失败', LOCKED: '锁定' }
const resultType = { SUCCESS: 'success', FAIL: 'danger', LOCKED: 'warning' }

const loading = ref(false)
const exporting = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const filter = reactive({ result: '', phone: '', startDate: '', endDate: '' })

async function load() {
  loading.value = true
  try {
    const data = await listLoginLogs({
      page: page.value,
      pageSize: pageSize.value,
      result: filter.result || undefined,
      phone: filter.phone || undefined,
      startDate: filter.startDate || undefined,
      endDate: filter.endDate || undefined
    })
    list.value = data.list || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

function reset() {
  Object.assign(filter, { result: '', phone: '', startDate: '', endDate: '' })
  search()
}

async function exportLogs() {
  exporting.value = true
  try {
    await downloadLoginLogs({
      result: filter.result || undefined,
      phone: filter.phone || undefined,
      startDate: filter.startDate || undefined,
      endDate: filter.endDate || undefined
    })
    ElMessage.success('登录日志已导出')
  } catch {
    ElMessage.error('导出失败，请确认已登录且具备导出权限')
  } finally {
    exporting.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">登录日志</h2>
      <p class="page-subtitle">记录登录成功 / 失败 / 锁定（只记录手机号、IP、UA，不记录密码）；IP 仅信任可信代理的 X-Forwarded-For</p>
    </div>

    <div class="toolbar">
      <el-select v-model="filter.result" placeholder="全部结果" clearable style="width: 120px" @change="search">
        <el-option label="成功" value="SUCCESS" />
        <el-option label="失败" value="FAIL" />
        <el-option label="锁定" value="LOCKED" />
      </el-select>
      <el-input v-model="filter.phone" placeholder="手机号" clearable style="width: 160px" @keyup.enter="search" />
      <el-date-picker v-model="filter.startDate" type="date" value-format="YYYY-MM-DD" placeholder="开始日期" style="width: 140px" />
      <el-date-picker v-model="filter.endDate" type="date" value-format="YYYY-MM-DD" placeholder="结束日期" style="width: 140px" />
      <el-button type="primary" @click="search">查询</el-button>
      <el-button @click="reset">重置</el-button>
      <el-button type="success" :loading="exporting" style="margin-left: auto" @click="exportLogs">导出 Excel</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无登录日志">
      <el-table-column prop="id" label="日志ID" width="80" />
      <el-table-column label="用户" width="150">
        <template #default="{ row }">
          {{ row.real_name || '—' }}
          <div class="sub">{{ row.phone || '' }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="ip" label="IP" width="150" />
      <el-table-column prop="user_agent" label="User-Agent" min-width="220" show-overflow-tooltip />
      <el-table-column label="结果" width="90">
        <template #default="{ row }">
          <el-tag :type="resultType[row.result] || 'info'" size="small">{{ RESULT[row.result] || row.result }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="reason" label="原因" min-width="130" show-overflow-tooltip />
      <el-table-column prop="created_at" label="时间" width="170" />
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
