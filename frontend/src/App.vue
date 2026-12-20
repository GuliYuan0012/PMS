<script setup>
import { computed, watch, ref, watchEffect } from 'vue'
import { useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useBreakpoint } from '@/composables/useBreakpoint'
import AppHeader from '@/components/AppHeader.vue'
import MobileTabBar from '@/components/MobileTabBar.vue'
import AppSidebar from '@/components/AppSidebar.vue'
import GlobalLoadingBar from '@/components/GlobalLoadingBar.vue'
import RouteProgressBar from '@/components/RouteProgressBar.vue'
import MobileReadonlyNotice from '@/components/MobileReadonlyNotice.vue'
import { isMobileReadonlyRoute, setMobileReadonly } from '@/utils/pageMode'

const auth = useAuthStore()
const route = useRoute()
const { isMobile, isTablet, isDesktop } = useBreakpoint()
const drawerOpen = ref(false)

// 切回平板/桌面或退出登录时关闭抽屉
watch(isMobile, (mobile) => {
  if (!mobile) drawerOpen.value = false
})
watch(() => auth.isLoggedIn, (loggedIn) => {
  if (!loggedIn) drawerOpen.value = false
})

const MOBILE_TAB_PATHS = ['/orders', '/my/bills', '/messages', '/me/profile']
const showMobileTab = computed(() =>
  auth.isLoggedIn && auth.role === 'RESIDENT' && isMobile.value && MOBILE_TAB_PATHS.includes(route.path))

const readonlyMode = computed(() =>
  isMobileReadonlyRoute(route.path, auth.role, isMobile.value))

watchEffect(() => {
  setMobileReadonly(readonlyMode.value)
})

const shellClass = computed(() => ({
  'layout-mobile': isMobile.value,
  'layout-tablet': isTablet.value,
  'layout-desktop': isDesktop.value
}))
</script>

<template>
  <div class="app-shell" :class="shellClass">
    <GlobalLoadingBar />
    <RouteProgressBar />
    <AppHeader :show-menu-button="isMobile" @toggle-menu="drawerOpen = true" />
    <div class="app-body">
      <!-- ≥992 常驻侧栏；768~991 折叠图标栏；<768 使用抽屉 -->
      <AppSidebar v-if="auth.isLoggedIn && !isMobile" :collapsed="isTablet" />
      <main
        class="app-main"
        :class="{ 'is-single-column': isMobile, 'has-mobile-tab': showMobileTab, 'is-mobile-readonly': readonlyMode }"
      >
        <MobileReadonlyNotice v-if="readonlyMode" />
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </main>
    </div>
    <MobileTabBar v-if="showMobileTab" />

    <el-drawer
      v-if="auth.isLoggedIn"
      v-model="drawerOpen"
      direction="ltr"
      size="264px"
      :with-header="false"
      class="pms-nav-drawer"
      aria-label="导航菜单"
    >
      <AppSidebar in-drawer @navigate="drawerOpen = false" />
    </el-drawer>
  </div>
</template>

<style>
* { box-sizing: border-box; }

.app-shell { min-height: 100vh; }

.app-body {
  display: flex;
  align-items: flex-start;
  min-height: calc(100vh - var(--pms-header-height));
}

.app-main {
  flex: 1;
  min-width: 0;
  padding: var(--pms-spacing-24) var(--pms-spacing-24) 56px;
  max-width: var(--pms-content-max-width);
}

/* 768~991：图标栏 + 紧凑内容区 */
.app-shell.layout-tablet .app-main {
  padding: var(--pms-spacing-16) var(--pms-spacing-16) 48px;
}

@media (max-width: 767.98px) {
  .app-main.is-mobile-readonly .list-actions,
  .app-main.is-mobile-readonly .rt-card-actions,
  .app-main.is-mobile-readonly .lp-head-actions,
  .app-main.is-mobile-readonly .rooms-head .el-button,
  .app-main.is-mobile-readonly .node-actions {
    display: none !important;
  }
}

/* <768：抽屉导航 + 单列内容 */
.app-shell.layout-mobile .app-body {
  flex-direction: column;
}
.app-shell.layout-mobile .app-main,
.app-main.is-single-column {
  width: 100%;
  max-width: none;
  padding: var(--pms-spacing-16) var(--pms-spacing-12) 40px;
}

/* 底部 tab 导航占位（移动端） */
.app-shell.layout-mobile .app-main.has-mobile-tab {
  padding-bottom: calc(58px + env(safe-area-inset-bottom) + var(--pms-spacing-16));
}

/* 抽屉内导航 */
.pms-nav-drawer .el-drawer__body {
  padding: 0;
  overflow: hidden;
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity var(--pms-transition-fast), transform var(--pms-transition-fast);
}
.fade-enter-from { opacity: 0; transform: translateY(6px); }
.fade-leave-to { opacity: 0; }
</style>
