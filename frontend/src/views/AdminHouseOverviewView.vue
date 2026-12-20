<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/api/request'
import StatusBadge from '@/components/StatusBadge.vue'

const props = defineProps({
  houses: { type: Array, default: null },
  embedded: { type: Boolean, default: false }
})

const loading = ref(false)
const loadedHouses = ref([])
const houseList = computed(() => props.houses ?? loadedHouses.value)

/** 当前下钻层级：phase（期）→ unit（单元）→ floor（楼层房屋） */
const level = ref('phase')
const activePhase = ref('')
const activeUnit = ref('')

/** 期：按 building_no 分组 */
const phases = computed(() => {
  const map = new Map()
  for (const h of houseList.value) {
    const key = h.building_no || '未知'
    if (!map.has(key)) map.set(key, { name: key, units: new Set(), houses: 0 })
    const item = map.get(key)
    item.units.add(h.unit_no || '1')
    item.houses += 1
  }
  return [...map.values()]
    .sort((a, b) => String(a.name).localeCompare(String(b.name), 'zh-CN', { numeric: true }))
    .map((p) => ({ ...p, unitCount: p.units.size }))
})

/** 单元：当前期下的 unit_no 分组 */
const units = computed(() => {
  const map = new Map()
  for (const h of houseList.value) {
    if ((h.building_no || '未知') !== activePhase.value) continue
    const key = h.unit_no || '1'
    if (!map.has(key)) map.set(key, { name: key, floors: new Set(), houses: 0 })
    const item = map.get(key)
    item.floors.add(floorOf(h.room_no))
    item.houses += 1
  }
  return [...map.values()]
    .sort((a, b) => String(a.name).localeCompare(String(b.name), 'zh-CN', { numeric: true }))
    .map((u) => ({ ...u, floorCount: u.floors.size }))
})

/** 楼层：当前期 + 当前单元下的房屋，按楼层分组 */
const floors = computed(() => {
  const map = new Map()
  for (const h of houseList.value) {
    if ((h.building_no || '未知') !== activePhase.value) continue
    if ((h.unit_no || '1') !== activeUnit.value) continue
    const f = floorOf(h.room_no)
    if (!map.has(f)) map.set(f, [])
    map.get(f).push(h)
  }
  return [...map.entries()]
    .sort((a, b) => Number(a[0]) - Number(b[0]))
    .map(([floor, list]) => ({
      floor,
      houses: list.sort((a, b) => String(a.room_no).localeCompare(String(b.room_no), 'zh-CN', { numeric: true }))
    }))
})

/** 房号 101 → 1 层，1203 → 12 层 */
function floorOf(roomNo) {
  const s = String(roomNo ?? '')
  if (s.length <= 2) return 1
  return Number(s.slice(0, -2)) || 1
}

function openPhase(p) {
  activePhase.value = p.name
  level.value = 'unit'
}

function openUnit(u) {
  activeUnit.value = u.name
  level.value = 'floor'
}

function backToPhase() {
  level.value = 'phase'
  activeUnit.value = ''
}

function backToUnit() {
  level.value = 'unit'
}

async function loadHouses() {
  loading.value = true
  try {
    const all = []
    let page = 1
    // 后端每页最多 50，循环取全量
    // eslint-disable-next-line no-constant-condition
    while (true) {
      const data = await request.get('/admin/houses', { params: { page, pageSize: 50 } })
      all.push(...(data.list || []))
      if (all.length >= (data.total || 0) || !(data.list || []).length) break
      page += 1
    }
    loadedHouses.value = all
  } catch {
    // 错误提示由请求拦截器统一显示（管理端技术错误含 requestId）
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  if (props.houses === null) loadHouses()
})
</script>

<template>
  <div class="page">
    <div v-if="!embedded" class="page-head">
      <h2 class="page-title">房屋总览</h2>
      <p class="page-subtitle">按「期 → 单元 → 楼层」逐级查看房屋分布</p>
    </div>

    <div class="crumb">
      <el-button link :type="level === 'phase' ? 'primary' : ''" @click="backToPhase">全部期数</el-button>
      <template v-if="level !== 'phase'">
        <span class="sep">/</span>
        <el-button link @click="backToUnit">{{ activePhase }} 期</el-button>
      </template>
      <template v-if="level === 'floor'">
        <span class="sep">/</span>
        <span class="current">{{ activeUnit }} 单元</span>
      </template>
      <el-tag type="info" effect="plain" round class="total">共 {{ houseList.length }} 套房屋</el-tag>
    </div>

    <!-- 第一层：期数 -->
    <div v-if="level === 'phase'">
      <el-skeleton v-if="loading" :rows="3" animated />
      <el-empty v-else-if="!phases.length" description="暂无房屋数据" />
      <el-row v-else :gutter="16">
        <el-col v-for="p in phases" :key="p.name" :xs="24" :sm="12" :md="8">
          <el-card shadow="hover" class="tile" @click="openPhase(p)">
            <div class="tile-title">{{ p.name }} 期</div>
            <div class="tile-meta">
              <span>{{ p.unitCount }} 个单元</span>
              <span>{{ p.houses }} 套房屋</span>
            </div>
          </el-card>
        </el-col>
      </el-row>
    </div>

    <!-- 第二层：单元 -->
    <div v-else-if="level === 'unit'">
      <el-empty v-if="!units.length" description="该期下暂无单元" />
      <el-row v-else :gutter="16">
        <el-col v-for="u in units" :key="u.name" :xs="24" :sm="12" :md="8">
          <el-card shadow="hover" class="tile" @click="openUnit(u)">
            <div class="tile-title">{{ u.name }} 单元</div>
            <div class="tile-meta">
              <span>{{ u.floorCount }} 个楼层</span>
              <span>{{ u.houses }} 套房屋</span>
            </div>
          </el-card>
        </el-col>
      </el-row>
    </div>

    <!-- 第三层：楼层房屋 -->
    <div v-else>
      <el-empty v-if="!floors.length" description="该单元下暂无房屋" />
      <el-card v-for="f in floors" :key="f.floor" shadow="never" class="floor-card">
        <template #header>
          <span class="floor-title">{{ f.floor }} 层</span>
          <span class="floor-count">{{ f.houses.length }} 套</span>
        </template>
        <div class="rooms">
          <div v-for="h in f.houses" :key="h.id" class="room">
            <div class="room-no">{{ h.room_no }}</div>
            <div class="room-area">{{ h.area }} ㎡</div>
            <StatusBadge module="HOUSE_STATUS" :status="h.status" size="sm" />
          </div>
        </div>
      </el-card>
    </div>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.crumb { display: flex; align-items: center; gap: 6px; }
.sep { color: #c0c4cc; }
.current { color: var(--pms-primary); font-weight: 600; }
.total { margin-left: auto; }
.tile { cursor: pointer; margin-bottom: 16px; }
.tile-title { font-size: 18px; font-weight: 700; margin-bottom: 8px; }
.tile-meta { display: flex; gap: 16px; color: var(--pms-muted); font-size: 13px; }
.floor-card { margin-bottom: 16px; }
.floor-title { font-weight: 600; margin-right: 10px; }
.floor-count { color: var(--pms-muted); font-size: 12px; }
.rooms { display: flex; flex-wrap: wrap; gap: 12px; }
.room {
  width: 120px;
  padding: 10px 12px;
  border: 1px solid var(--pms-border);
  border-radius: 10px;
  background: #fafbff;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.room-no { font-weight: 600; font-size: 15px; }
.room-area { color: var(--pms-muted); font-size: 12px; }
</style>
