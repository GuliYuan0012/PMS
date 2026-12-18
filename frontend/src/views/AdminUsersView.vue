<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api/request'
import { USER_STATUS, label } from '@/utils/labels'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const query = reactive({ keyword: '', userType: '', status: '' })

const typeText = { RESIDENT: '住户', STAFF: '物业员工', ADMIN: '系统管理员' }
const statusType = { ACTIVE: 'success', DISABLED: 'danger', LOCKED: 'warning' }

async function load() {
  loading.value = true
  try {
    const data = await request.get('/admin/users', {
      params: {
        page: page.value,
        pageSize: pageSize.value,
        keyword: query.keyword || undefined,
        userType: query.userType || undefined,
        status: query.status || undefined
      }
    })
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}

async function toggle(row) {
  const next = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  try {
    await ElMessageBox.confirm(
      `确认将「${row.realName}」${{ DISABLED: '禁用', ACTIVE: '启用' }[next]}？`,
      '操作确认'
    )
  } catch {
    return
  }
  await request.patch(`/admin/users/${row.id}/status`, { status: next })
  ElMessage.success('已更新')
  load()
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">用户管理</h2>
      <p class="page-subtitle">查看账号信息并启用/禁用账号</p>
    </div>

    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="手机号 / 姓名" clearable style="width: 200px" @keyup.enter="load" />
      <el-select v-model="query.userType" placeholder="全部角色" clearable style="width: 140px">
        <el-option label="住户" value="RESIDENT" />
        <el-option label="物业员工" value="STAFF" />
        <el-option label="系统管理员" value="ADMIN" />
      </el-select>
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px">
        <el-option label="正常" value="ACTIVE" />
        <el-option label="已禁用" value="DISABLED" />
        <el-option label="已锁定" value="LOCKED" />
      </el-select>
      <el-button type="primary" @click="page = 1; load()">查询</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="没有匹配的用户">
      <el-table-column prop="id" label="#" width="70" />
      <el-table-column prop="phone" label="手机号" width="140" />
      <el-table-column prop="realName" label="姓名" width="140" />
      <el-table-column label="角色" width="130">
        <template #default="{ row }">{{ typeText[row.userType] || row.userType }}</template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusType[row.status] || 'info'">{{ label(USER_STATUS, row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="注册时间" width="180" />
      <el-table-column label="操作" width="120">
        <template #default="{ row }">
          <el-button :type="row.status === 'ACTIVE' ? 'danger' : 'success'" link @click="toggle(row)">
            {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
          </el-button>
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
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 12px; flex-wrap: wrap; }
</style>