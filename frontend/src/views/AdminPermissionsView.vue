<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/api/request'
import PageGuide from '@/components/PageGuide.vue'

const loading = ref(false)
const saving = ref(false)
const roles = ref([])
const permissions = ref([])
const granted = reactive({})
const activeRole = ref('RESIDENT')

const roleText = { RESIDENT: '住户', STAFF: '物业员工', ADMIN: '系统管理员' }

const grouped = computed(() => {
  const map = {}
  for (const p of permissions.value) {
    if (!map[p.module]) map[p.module] = []
    map[p.module].push(p)
  }
  return map
})

const current = computed({
  get: () => granted[activeRole.value] || [],
  set: (v) => { granted[activeRole.value] = v }
})

async function load() {
  loading.value = true
  try {
    const data = await request.get('/admin/permissions')
    roles.value = data.roles
    permissions.value = data.permissions
    Object.keys(data.granted).forEach((r) => { granted[r] = data.granted[r] })
    if (!roles.value.includes(activeRole.value)) activeRole.value = roles.value[0]
  } finally {
    loading.value = false
  }
}

async function save() {
  saving.value = true
  try {
    await request.put(`/admin/permissions/${activeRole.value}`, { codes: current.value })
    ElMessage.success('已保存，重新登录后生效')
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
      <h2 class="page-title">权限配置</h2>
      <p class="page-subtitle">为每种角色勾选可用权限点，保存后重新登录生效</p>
    </div>

    <el-card v-loading="loading" shadow="never">
      <el-tabs v-model="activeRole">
        <el-tab-pane v-for="r in roles" :key="r" :label="roleText[r] || r" :name="r">
          <el-checkbox-group v-model="current" class="groups">
            <div v-for="(items, module) in grouped" :key="module" class="group">
              <div class="module">{{ module }}</div>
              <el-checkbox v-for="p in items" :key="p.code" :value="p.code" :label="p.code">
                {{ p.description }}<span class="code">{{ p.code }}</span>
              </el-checkbox>
            </div>
          </el-checkbox-group>
        </el-tab-pane>
      </el-tabs>

      <div class="footer">
        <el-tag type="info" effect="plain">已选 {{ current.length }} 项</el-tag>
        <el-button type="primary" :loading="saving" @click="save">保存{{ roleText[activeRole] }}权限</el-button>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.groups { display: flex; flex-direction: column; gap: 18px; }
.group { display: flex; flex-wrap: wrap; gap: 10px 20px; align-items: center; }
.module {
  width: 100%;
  font-size: 13px;
  font-weight: 600;
  color: var(--pms-primary);
  padding-bottom: 6px;
  border-bottom: 1px dashed var(--pms-border);
}
.code { color: #9ca3af; font-size: 12px; margin-left: 6px; }
.footer { display: flex; justify-content: space-between; align-items: center; margin-top: 20px; }
</style>