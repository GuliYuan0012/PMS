<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { listConfigs, createConfig, updateConfig } from '@/api/config'
import PageGuide from '@/components/PageGuide.vue'

const loading = ref(false)
const list = ref([])
const keyword = ref('')

const dialog = ref(false)
const editingKey = ref(null)
const saving = ref(false)
const form = reactive({ configKey: '', configValue: '', description: '', encrypted: false, configGroup: '通用' })

const groupOptions = computed(() => {
  const set = new Set(list.value.map((c) => c.configGroup || '通用'))
  if (!set.has('通用')) set.add('通用')
  return Array.from(set)
})

// 按分组展示（搜索过滤后仍保持分组）
const grouped = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  const map = new Map()
  for (const c of list.value) {
    if (kw) {
      const hay = `${c.configKey} ${c.description || ''} ${c.configGroup || ''}`.toLowerCase()
      if (!hay.includes(kw)) continue
    }
    const g = c.configGroup || '通用'
    if (!map.has(g)) map.set(g, [])
    map.get(g).push(c)
  }
  return Array.from(map.entries())
    .map(([name, items]) => ({ name, items }))
    .sort((a, b) => a.name.localeCompare(b.name, 'zh-CN'))
})

async function load() {
  loading.value = true
  try {
    list.value = await listConfigs()
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingKey.value = null
  Object.assign(form, { configKey: '', configValue: '', description: '', encrypted: false, configGroup: '通用' })
  dialog.value = true
}

function openEdit(row) {
  editingKey.value = row.configKey
  Object.assign(form, {
    configKey: row.configKey,
    configValue: row.encrypted ? '' : (row.configValue ?? ''),
    description: row.description || '',
    encrypted: !!row.encrypted,
    configGroup: row.configGroup || '通用'
  })
  dialog.value = true
}

async function save() {
  if (!editingKey.value && !form.configKey) {
    ElMessage.warning('请填写配置名称')
    return
  }
  if (!editingKey.value && !form.configValue) {
    ElMessage.warning('请填写配置内容')
    return
  }
  saving.value = true
  try {
    if (editingKey.value) {
      const payload = { description: form.description || null, configGroup: form.configGroup || '通用' }
      // 加密项不回显明文：value 留空表示保持原值
      if (form.configValue !== '' && form.configValue !== undefined) {
        payload.configValue = form.configValue
      }
      await updateConfig(editingKey.value, payload)
      ElMessage.success('已保存，修改即时生效')
    } else {
      await createConfig({
        configKey: form.configKey,
        configValue: form.configValue,
        description: form.description || null,
        encrypted: form.encrypted,
        configGroup: form.configGroup || '通用'
      })
      ElMessage.success('配置已新增')
    }
    dialog.value = false
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <PageGuide />
    <div class="page-head">
      <h2 class="page-title">系统配置</h2>
      <p class="page-subtitle">
        启动加载 + 缓存 + 修改即时生效；按分组展示；敏感配置加密存储，修改写审计
      </p>
    </div>

    <div class="toolbar">
      <el-input v-model="keyword" placeholder="搜索配置键 / 说明 / 分组" clearable style="width: 260px" />
      <el-button @click="load">刷新</el-button>
      <el-button type="primary" style="margin-left: auto" @click="openCreate">新增配置</el-button>
    </div>

    <div v-loading="loading" class="groups">
      <el-card v-for="g in grouped" :key="g.name" shadow="never" class="group-card">
        <template #header>
          <div class="group-head">
            <span class="group-name">{{ g.name }}</span>
            <el-tag size="small" type="info">{{ g.items.length }} 项</el-tag>
          </div>
        </template>
        <el-table :data="g.items" stripe empty-text="暂无配置">
          <el-table-column prop="configKey" label="配置键" min-width="220" />
          <el-table-column label="配置值" min-width="160">
            <template #default="{ row }">
              <span v-if="row.encrypted" class="muted">******（已加密）</span>
              <span v-else>{{ row.configValue }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="description" label="说明" min-width="220" show-overflow-tooltip />
          <el-table-column label="加密" width="80">
            <template #default="{ row }">
              <el-tag :type="row.encrypted ? 'warning' : 'info'" size="small">{{ row.encrypted ? '是' : '否' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="updatedBy" label="修改人" width="90" />
          <el-table-column prop="updatedAt" label="最后修改时间" width="170" />
          <el-table-column label="操作" width="100">
            <template #default="{ row }">
              <el-button type="primary" link @click="openEdit(row)">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
      <el-empty v-if="!grouped.length" description="暂无配置" />
    </div>

    <el-dialog v-model="dialog" :title="editingKey ? '编辑配置' : '新增配置'" width="540px">
      <el-form label-width="90px">
        <el-form-item label="配置键" required>
          <el-input v-model="form.configKey" :disabled="!!editingKey" maxlength="100" placeholder="如 security.login.max-failures" />
        </el-form-item>
        <el-form-item label="配置分组">
          <el-select v-model="form.configGroup" filterable allow-create default-first-option placeholder="选择或输入分组" style="width: 100%">
            <el-option v-for="g in groupOptions" :key="g" :label="g" :value="g" />
          </el-select>
        </el-form-item>
        <el-form-item label="配置值" :required="!editingKey">
          <el-input v-model="form.configValue" maxlength="1000" type="textarea" :rows="2"
                    :placeholder="editingKey ? '留空表示保持原值（加密项不回显明文）' : '配置值'" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" maxlength="200" />
        </el-form-item>
        <el-form-item v-if="!editingKey" label="加密存储">
          <el-switch v-model="form.encrypted" />
          <span class="hint" style="margin-left: 10px">开启后库中保存 AES-GCM 密文</span>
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
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.groups { display: flex; flex-direction: column; gap: 16px; }
.group-head { display: flex; align-items: center; gap: 8px; }
.group-name { font-weight: 600; }
.muted { color: var(--pms-muted); }
.hint { color: var(--pms-muted); font-size: 12px; }
</style>
