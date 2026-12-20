<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/api/request'
import ListPage from '@/components/ListPage.vue'
import ListActions from '@/components/ListActions.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusOptions } from '@/config/statusMap'
import { DANGER_CONFIRM } from '@/config/confirmMessages'

const loading = ref(false)
const actingId = ref(null)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const query = reactive({ keyword: '', status: '' })

const columns = [
  { prop: 'id', label: 'ID', width: 70, priority: 'low' },
  { prop: 'name', label: '名称', minWidth: 140, priority: 'high' },
  { prop: 'address', label: '地址', minWidth: 180, priority: 'medium' },
  { prop: 'area', label: '占地面积(㎡)', width: 130, priority: 'high', align: 'right' },
  { prop: 'buildingCount', label: '楼栋数', width: 90, priority: 'low', align: 'right' },
  { prop: 'propertyCompany', label: '物业公司', minWidth: 130, priority: 'low' },
  { prop: 'contactName', label: '联系人', width: 100, priority: 'low' },
  { prop: 'contactPhone', label: '联系电话', width: 130, priority: 'medium' },
  { prop: 'status', label: '状态', width: 90, priority: 'high', slot: 'status' }
]

const activeFilterCount = computed(() =>
  (query.keyword.trim() ? 1 : 0) + (query.status ? 1 : 0))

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

function search() {
  page.value = 1
  load()
}

function reset() {
  query.keyword = ''
  query.status = ''
  page.value = 1
  load()
}

function onPageChange({ page: nextPage, pageSize: nextSize }) {
  page.value = nextPage
  if (nextSize && nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
  }
  load()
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
    ElMessage.warning('请填写小区名称和地址')
    return
  }
  if (!form.area || Number(form.area) <= 0) {
    ElMessage.warning('占地面积要大于 0')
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
  if (actingId.value) return
  actingId.value = row.id
  try {
    await request.delete(`/admin/projects/${row.id}`)
    ElMessage.success('已删除')
    await load()
  } catch {
    // 错误提示由请求拦截器统一显示（如「仍有楼栋，禁止删除」）
  } finally {
    actingId.value = null
  }
}

function rowActions(row) {
  return [
    { key: 'edit', label: '编辑', icon: 'edit' },
    { key: 'delete', label: '删除', icon: 'trash', type: 'danger', loading: Number(actingId.value) === Number(row.id), confirm: DANGER_CONFIRM.deleteProject(row.name) }
  ]
}

function onRowAction(key, row) {
  if (key === 'edit') openEdit(row)
  else if (key === 'delete') remove(row)
}

onMounted(load)
</script>

<template>
  <ListPage
    title="小区管理"
    subtitle="维护小区（项目）档案，删除前会校验是否仍有关联楼栋"
    :columns="columns"
    :data="list"
    :loading="loading"
    :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
    :hide-on-single-page="true"
    empty-text="暂无小区"
    empty-hint="点击右上角「新增小区」创建第一个小区，或调整筛选条件"
    :active-filter-count="activeFilterCount"
    :filtered="activeFilterCount > 0"
    @search="search"
    @reset="reset"
    @clear-filters="reset"
    @page-change="onPageChange"
  >
    <template #header-actions>
      <el-button type="primary" plain @click="openCreate">新增小区</el-button>
    </template>
    <template #filters>
      <el-input v-model="query.keyword" placeholder="按小区名称搜索" clearable @keyup.enter="search" />
      <el-select v-model="query.status" placeholder="全部状态" clearable>
        <el-option v-for="opt in statusOptions('PROJECT')" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>
    </template>
    <template #status="{ row }">
      <StatusBadge module="PROJECT" :status="row.status" size="sm" />
    </template>
    <template #row-actions="{ row }">
      <ListActions :row="row" :actions="rowActions(row)" @action="onRowAction" />
    </template>
    <template #empty-action>
      <el-button type="primary" plain @click="openCreate">新增小区</el-button>
    </template>
  </ListPage>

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
          <el-radio v-for="opt in statusOptions('PROJECT')" :key="opt.value" :value="opt.value">{{ opt.label }}</el-radio>
        </el-radio-group>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="dialog = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="save">保存</el-button>
    </template>
  </el-dialog>
</template>
