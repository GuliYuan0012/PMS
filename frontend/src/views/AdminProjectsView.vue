<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api/request'
import { label } from '@/utils/labels'

const PROJECT_STATUS = { ENABLED: '启用', DISABLED: '停用' }
const statusType = { ENABLED: 'success', DISABLED: 'info' }

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const query = reactive({ keyword: '', status: '' })

const dialog = ref(false)
const editingId = ref(null)
const saving = ref(false)
const form = reactive({
  name: '', address: '', area: null, buildingCount: 0,
  propertyCompany: '', contactName: '', contactPhone: '', status: 'ENABLED'
})

async function load() {
  loading.value = true
  try {
    const data = await request.get('/admin/projects', {
      params: {
        page: page.value,
        pageSize: pageSize.value,
        keyword: query.keyword || undefined,
        status: query.status || undefined
      }
    })
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    name: '', address: '', area: null, buildingCount: 0,
    propertyCompany: '', contactName: '', contactPhone: '', status: 'ENABLED'
  })
  dialog.value = true
}

function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name, address: row.address, area: row.area, buildingCount: row.buildingCount,
    propertyCompany: row.propertyCompany || '', contactName: row.contactName || '',
    contactPhone: row.contactPhone || '', status: row.status
  })
  dialog.value = true
}

async function save() {
  if (!form.name || !form.address) {
    ElMessage.warning('请填写小区名称与地址')
    return
  }
  if (!form.area || Number(form.area) <= 0) {
    ElMessage.warning('占地面积必须大于 0')
    return
  }
  saving.value = true
  try {
    const payload = {
      ...form,
      area: Number(form.area),
      buildingCount: Number(form.buildingCount || 0)
    }
    if (editingId.value) {
      await request.put(`/admin/projects/${editingId.value}`, payload)
      ElMessage.success('已保存')
    } else {
      await request.post('/admin/projects', payload)
      ElMessage.success('已新增')
    }
    dialog.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function remove(row) {
  try {
    await ElMessageBox.confirm(`确认删除小区「${row.name}」？`, '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await request.delete(`/admin/projects/${row.id}`)
    ElMessage.success('已删除')
    load()
  } catch {
    // 错误提示由请求拦截器统一显示（如「仍有楼栋，禁止删除」）
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">小区管理</h2>
      <p class="page-subtitle">维护小区（项目）档案，删除前会校验是否仍有关联楼栋</p>
    </div>

    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="按小区名称搜索" clearable style="width: 220px" @keyup.enter="page = 1; load()" />
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px">
        <el-option label="启用" value="ENABLED" />
        <el-option label="停用" value="DISABLED" />
      </el-select>
      <el-button type="primary" @click="page = 1; load()">查询</el-button>
      <el-button @click="query.keyword = ''; query.status = ''; page = 1; load()">重置</el-button>
      <el-button type="primary" plain style="margin-left: auto" @click="openCreate">新增小区</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无小区">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column prop="address" label="地址" min-width="180" show-overflow-tooltip />
      <el-table-column label="占地面积(㎡)" width="130">
        <template #default="{ row }">{{ row.area }}</template>
      </el-table-column>
      <el-table-column prop="buildingCount" label="楼栋数" width="90" />
      <el-table-column prop="propertyCompany" label="物业公司" min-width="130" show-overflow-tooltip />
      <el-table-column prop="contactName" label="联系人" width="100" />
      <el-table-column prop="contactPhone" label="联系电话" width="130" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="statusType[row.status] || 'info'">{{ label(PROJECT_STATUS, row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button type="primary" link @click="openEdit(row)">编辑</el-button>
          <el-button type="danger" link @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-if="total > pageSize"
      v-model:current-page="page"
      :page-size="pageSize"
      :total="total"
      layout="total, prev, pager, next"
      style="margin-top: 16px"
      @current-change="load"
    />

    <el-dialog v-model="dialog" :title="editingId ? '编辑小区' : '新增小区'" width="520px">
      <el-form label-width="96px">
        <el-form-item label="名称" required>
          <el-input v-model="form.name" maxlength="50" placeholder="全局唯一" />
        </el-form-item>
        <el-form-item label="地址" required>
          <el-input v-model="form.address" maxlength="200" />
        </el-form-item>
        <el-form-item label="占地面积" required>
          <el-input v-model="form.area" placeholder="单位：㎡，必须大于 0" />
        </el-form-item>
        <el-form-item label="楼栋数">
          <el-input v-model="form.buildingCount" placeholder="0" />
        </el-form-item>
        <el-form-item label="物业公司">
          <el-input v-model="form.propertyCompany" maxlength="100" />
        </el-form-item>
        <el-form-item label="联系人">
          <el-input v-model="form.contactName" maxlength="50" />
        </el-form-item>
        <el-form-item label="联系电话">
          <el-input v-model="form.contactPhone" maxlength="11" placeholder="11 位手机号" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio value="ENABLED">启用</el-radio>
            <el-radio value="DISABLED">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 12px; flex-wrap: wrap; align-items: center; }
</style>