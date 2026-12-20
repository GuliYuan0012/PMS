<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api/request'
import { CHARGE_TYPE, label } from '@/utils/labels'
import StatusBadge from '@/components/StatusBadge.vue'
import { DANGER_CONFIRM } from '@/config/confirmMessages'

const tab = ref('houses')
const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const keyword = ref('')

const houseDialog = ref(false)
const houseForm = reactive({ buildingNo: '', unitNo: '', roomNo: '', area: 90, projectId: null })
const projectOptions = ref([])

const drawer = ref(false)
const currentHouse = ref(null)
const residents = ref([])
const bindForm = reactive({ userId: '', role: 'OWNER' })

const feeItems = ref([])
const feeDialog = ref(false)
const feeForm = reactive({ name: '', chargeType: 'AREA', unitPriceFen: 500 })

const roleText = { OWNER: '业主', FAMILY: '家庭成员', TENANT: '租户' }

async function loadHouses() {
  loading.value = true
  try {
    const data = await request.get('/admin/houses', {
      params: { page: page.value, pageSize: pageSize.value, keyword: keyword.value || undefined }
    })
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}

async function loadProjects() {
  try {
    const data = await request.get('/admin/projects', { params: { page: 1, pageSize: 50 } })
    projectOptions.value = data.list || []
  } catch {
    projectOptions.value = []
  }
}

async function createHouse() {
  await request.post('/admin/houses', { ...houseForm, area: Number(houseForm.area), projectId: houseForm.projectId ? Number(houseForm.projectId) : null })
  ElMessage.success('房屋已创建')
  houseDialog.value = false
  loadHouses()
}

async function openResidents(row) {
  currentHouse.value = row
  residents.value = await request.get(`/admin/houses/${row.id}/residents`)
  drawer.value = true
}

async function bind() {
  if (!bindForm.userId) {
    ElMessage.warning('请填写用户编号')
    return
  }
  await request.post(`/admin/houses/${currentHouse.value.id}/residents`, {
    userId: Number(bindForm.userId),
    role: bindForm.role
  })
  ElMessage.success('已绑定')
  residents.value = await request.get(`/admin/houses/${currentHouse.value.id}/residents`)
}

async function unbind(row) {
  try {
    await ElMessageBox.confirm(DANGER_CONFIRM.unbindResident(row.real_name || '该住户'), '解绑确认', { type: 'warning' })
  } catch {
    return
  }
  await request.delete(`/admin/houses/${currentHouse.value.id}/residents/${row.id}`)
  ElMessage.success('已解绑')
  residents.value = await request.get(`/admin/houses/${currentHouse.value.id}/residents`)
}

async function loadFeeItems() {
  feeItems.value = await request.get('/admin/fee-items')
}

async function createFeeItem() {
  await request.post('/admin/fee-items', {
    ...feeForm,
    unitPriceFen: Number(feeForm.unitPriceFen)
  })
  ElMessage.success('费用项已创建')
  feeDialog.value = false
  loadFeeItems()
}

onMounted(() => {
  loadProjects()
  loadHouses()
  loadFeeItems()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">基础数据</h2>
      <p class="page-subtitle">房屋、住户关系与费用项</p>
    </div>

    <el-tabs v-model="tab">
      <el-tab-pane label="房屋" name="houses">
        <div class="toolbar">
          <el-input v-model="keyword" placeholder="楼栋 / 房号" clearable style="width: 200px" @keyup.enter="page = 1; loadHouses()" />
          <el-button type="primary" @click="page = 1; loadHouses()">查询</el-button>
          <el-button @click="houseDialog = true">新增房屋</el-button>
        </div>

        <el-table v-loading="loading" :data="list" stripe empty-text="暂无房屋" style="margin-top: 16px">
          <el-table-column prop="id" label="#" width="70" />
          <el-table-column prop="building_no" label="楼栋" width="100" />
          <el-table-column prop="unit_no" label="单元" width="100" />
          <el-table-column prop="room_no" label="房号" width="110" />
          <el-table-column prop="area" label="面积(㎡)" width="110" />
          <el-table-column label="状态" width="110"><template #default="{ row }"><StatusBadge module="HOUSE_STATUS" :status="row.status" size="sm" /></template></el-table-column>
          <el-table-column label="操作">
            <template #default="{ row }">
              <el-button type="primary" link @click="openResidents(row)">住户关系</el-button>
            </template>
          </el-table-column>
        </el-table>

        <el-pagination
          v-if="total > pageSize"
          v-model:current-page="page"
          :page-size="pageSize"
          :total="total"
          layout="prev, pager, next"
          style="margin-top: 16px"
          @current-change="loadHouses"
        />
      </el-tab-pane>

      <el-tab-pane label="费用项" name="fees">
        <div class="toolbar">
          <el-button type="primary" @click="feeDialog = true">新增费用项</el-button>
        </div>
        <el-table :data="feeItems" stripe empty-text="暂无费用项" style="margin-top: 16px">
          <el-table-column prop="id" label="#" width="70" />
          <el-table-column prop="name" label="名称" />
          <el-table-column label="计费方式" width="130"><template #default="{ row }">{{ label(CHARGE_TYPE, row.charge_type) }}</template></el-table-column>
          <el-table-column label="单价" width="140">
            <template #default="{ row }">¥{{ (row.unit_price_fen / 100).toFixed(2) }}</template>
          </el-table-column>
          <el-table-column label="启用" width="100">
            <template #default="{ row }">
              <el-tag :type="row.enabled ? 'success' : 'info'">{{ row.enabled ? '是' : '否' }}</el-tag>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="houseDialog" title="新增房屋" width="440px">
      <el-form label-width="80px">
        <el-form-item label="所属小区">
          <el-select v-model="houseForm.projectId" placeholder="默认第一个启用小区" clearable style="width: 100%">
            <el-option v-for="pj in projectOptions" :key="pj.id" :label="pj.name" :value="pj.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="楼栋号"><el-input v-model="houseForm.buildingNo" /></el-form-item>
        <el-form-item label="单元号"><el-input v-model="houseForm.unitNo" /></el-form-item>
        <el-form-item label="房号"><el-input v-model="houseForm.roomNo" /></el-form-item>
        <el-form-item label="面积"><el-input v-model="houseForm.area" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="houseDialog = false">取消</el-button>
        <el-button type="primary" @click="createHouse">创建</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="drawer" :title="`住户关系 · ${currentHouse?.room_no || ''}`" size="460px">
      <el-form inline>
        <el-form-item label="用户ID"><el-input v-model="bindForm.userId" style="width: 110px" /></el-form-item>
        <el-form-item label="角色">
          <el-select v-model="bindForm.role" style="width: 120px">
            <el-option label="业主" value="OWNER" />
            <el-option label="家庭成员" value="FAMILY" />
            <el-option label="租户" value="TENANT" />
          </el-select>
        </el-form-item>
        <el-button type="primary" @click="bind">绑定</el-button>
      </el-form>

      <el-table :data="residents" size="small" empty-text="暂无住户">
        <el-table-column prop="real_name" label="姓名" width="100" />
        <el-table-column prop="phone" label="手机号" width="130" />
        <el-table-column label="角色" width="100">
          <template #default="{ row }">{{ roleText[row.role] || row.role }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <StatusBadge module="RESIDENT_STATUS" :status="row.status" size="sm" />
          </template>
        </el-table-column>
        <el-table-column label="操作">
          <template #default="{ row }">
            <el-button v-if="row.status === 'ACTIVE'" type="danger" link @click="unbind(row)">解绑</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <el-dialog v-model="feeDialog" title="新增费用项" width="440px">
      <el-form label-width="90px">
        <el-form-item label="名称"><el-input v-model="feeForm.name" /></el-form-item>
        <el-form-item label="计费方式">
          <el-select v-model="feeForm.chargeType">
            <el-option label="按面积" value="AREA" />
            <el-option label="固定金额" value="FIXED" />
            <el-option label="按表计费" value="METER" />
          </el-select>
        </el-form-item>
        <el-form-item label="单价(分)"><el-input v-model="feeForm.unitPriceFen" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="feeDialog = false">取消</el-button>
        <el-button type="primary" @click="createFeeItem">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 12px; flex-wrap: wrap; align-items: center; }
</style>