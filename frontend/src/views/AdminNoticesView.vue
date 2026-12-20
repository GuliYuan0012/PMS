<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api/request'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusOptions } from '@/config/statusMap'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import {
  adminNotices, createNotice, updateNotice, publishNotice,
  revokeNotice, deleteNotice, noticeReads
} from '@/api/notice'
import EmptyState from '@/components/EmptyState.vue'

const noticeStatusOptions = statusOptions('NOTICE')
const hasFilters = computed(() => Boolean(filter.status || filter.keyword.trim()))

function clearFilters() {
  filter.status = ''
  filter.keyword = ''
  page.value = 1
  load()
}

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const filter = reactive({ status: '', keyword: '' })
const actingId = ref(null)
const readsTargetId = ref(null)

const buildings = ref([])

const dialog = ref(false)
const editingId = ref(null)
const saving = ref(false)
const form = reactive({
  title: '', content: '', scopeType: 'ALL', scopeValue: '', status: 'DRAFT'
})

const readsDialog = ref(false)
const reads = ref([])
const readsTitle = ref('')

const buildingNames = computed(() => buildings.value)

async function loadBuildings() {
  try {
    const tree = await request.get('/admin/properties/tree')
    const names = new Set()
    for (const p of tree || []) {
      for (const b of p.buildings || []) {
        names.add(b.name)
      }
    }
    buildings.value = [...names]
  } catch {
    buildings.value = []
  }
}

async function load() {
  loading.value = true
  try {
    const data = await adminNotices({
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

function openCreate() {
  editingId.value = null
  Object.assign(form, { title: '', content: '', scopeType: 'ALL', scopeValue: '', status: 'DRAFT' })
  dialog.value = true
}

function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, {
    title: row.title, content: row.content,
    scopeType: row.scope_type, scopeValue: row.scope_value || '', status: row.status
  })
  dialog.value = true
}

async function save() {
  if (!form.title || !form.content) {
    ElMessage.warning('请填写公告标题和正文')
    return
  }
  if (form.scopeType === 'BUILDING' && !form.scopeValue) {
    ElMessage.warning('选择按楼栋发布时，请选择楼栋')
    return
  }
  saving.value = true
  try {
    const payload = {
      title: form.title,
      content: form.content,
      scopeType: form.scopeType,
      scopeValue: form.scopeType === 'BUILDING' ? form.scopeValue : null
    }
    if (editingId.value) {
      await updateNotice(editingId.value, payload)
      ElMessage.success('已保存')
    } else {
      await createNotice({ ...payload, status: form.status })
      ElMessage.success(form.status === 'PUBLISHED' ? '已创建并发布' : '已保存为草稿')
    }
    dialog.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function publish(row) {
  if (actingId.value) return
  try {
    await ElMessageBox.confirm(`确认发布公告「${row.title}」？发布后住户即可看到`, '发布确认')
  } catch {
    return
  }
  try {
    actingId.value = row.id
    await publishNotice(row.id)
    ElMessage.success('已发布')
    await load()
  } catch {
    // 拦截器已提示（如状态不允许）
  } finally {
    actingId.value = null
  }
}

async function revoke(row) {
  if (actingId.value) return
  try {
    await ElMessageBox.confirm(DANGER_CONFIRM.revokeNotice(row.title), '撤回确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    actingId.value = row.id
    await revokeNotice(row.id)
    ElMessage.success('已撤回')
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    actingId.value = null
  }
}

async function remove(row) {
  if (actingId.value) return
  try {
    await ElMessageBox.confirm(DANGER_CONFIRM.deleteNoticeDraft(row.title), '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    actingId.value = row.id
    await deleteNotice(row.id)
    ElMessage.success('已删除')
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    actingId.value = null
  }
}

async function showReads(row) {
  if (readsTargetId.value) return
  readsTargetId.value = row.id
  try {
    readsTitle.value = row.title
    reads.value = await noticeReads(row.id)
    readsDialog.value = true
  } finally {
    readsTargetId.value = null
  }
}

onMounted(async () => {
  await loadBuildings()
  await load()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">公告管理</h2>
      <p class="page-subtitle">草稿 → 发布 → 撤回；支持全部住户或指定楼栋</p>
    </div>

    <div class="toolbar">
      <el-input v-model="filter.keyword" placeholder="搜索标题/内容" clearable style="width: 220px" @keyup.enter="page = 1; load()" />
      <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 140px">
        <el-option v-for="opt in noticeStatusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>
      <el-button type="primary" @click="page = 1; load()">查询</el-button>
      <el-button @click="filter.status = ''; filter.keyword = ''; page = 1; load()">重置</el-button>
      <el-button type="primary" plain style="margin-left: auto" @click="openCreate">新增公告</el-button>
    </div>

    <el-table v-loading="loading && list.length > 0" :data="list" stripe empty-text="暂无公告">
        <template #empty>
          <div v-if="loading" style="padding: 12px 16px"><el-skeleton :rows="5" animated /></div>
          <EmptyState
            v-else
            title="暂无公告"
            description="还没有公告，点击「新增公告」创建并发布。"
            :filtered="hasFilters"
            @clear="clearFilters"
          />
        </template>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="title" label="标题" min-width="180" show-overflow-tooltip />
      <el-table-column label="范围" width="130">
        <template #default="{ row }">{{ row.scope_type === 'ALL' ? '全部住户' : row.scope_value }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
            <StatusBadge module="NOTICE" :status="row.status" size="sm" />
        </template>
      </el-table-column>
      <el-table-column prop="publisher_name" label="发布人" width="110" />
      <el-table-column prop="published_at" label="发布时间" width="170" />
      <el-table-column prop="read_count" label="已读" width="80" />
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.status !== 'PUBLISHED'" type="primary" link @click="openEdit(row)">编辑</el-button>
          <el-button v-if="row.status !== 'PUBLISHED'" type="success" link :loading="actingId === row.id" @click="publish(row)">发布</el-button>
          <el-button v-if="row.status === 'PUBLISHED'" type="warning" link :loading="actingId === row.id" @click="revoke(row)">撤回</el-button>
          <el-button v-if="row.status === 'DRAFT'" type="danger" link :loading="actingId === row.id" @click="remove(row)">删除</el-button>
          <el-button type="primary" link :loading="readsTargetId === row.id" @click="showReads(row)">阅读明细</el-button>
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

    <el-dialog v-model="dialog" :title="editingId ? '编辑公告' : '新增公告'" width="620px">
      <el-form label-width="92px">
        <el-form-item label="标题" required>
          <el-input v-model="form.title" maxlength="100" />
        </el-form-item>
        <el-form-item label="正文" required>
          <el-input v-model="form.content" type="textarea" :rows="8" placeholder="支持多行文本，按原样保存" />
        </el-form-item>
        <el-form-item label="发布范围">
          <el-radio-group v-model="form.scopeType">
            <el-radio value="ALL">全部住户</el-radio>
            <el-radio value="BUILDING">指定楼栋</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.scopeType === 'BUILDING'" label="楼栋">
          <el-select v-model="form.scopeValue" placeholder="选择楼栋" style="width: 100%">
            <el-option v-for="b in buildingNames" :key="b" :label="b" :value="b" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="!editingId" label="保存方式">
          <el-radio-group v-model="form.status">
            <el-radio value="DRAFT">保存为草稿</el-radio>
            <el-radio value="PUBLISHED">直接发布</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="readsDialog" :title="`阅读明细 · ${readsTitle}`" width="520px">
      <el-table :data="reads" size="small" empty-text="暂无阅读记录">
        <el-table-column prop="real_name" label="姓名" width="110" />
        <el-table-column prop="phone" label="手机号" width="130" />
        <el-table-column prop="read_at" label="阅读时间" />
      </el-table>
      <template #footer>
        <el-button @click="readsDialog = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
</style>
