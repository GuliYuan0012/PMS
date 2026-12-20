<script setup>
import { computed, watch, ref } from 'vue'
import { useAuthStore } from '@/stores/auth'
import { useBreakpoint } from '@/composables/useBreakpoint'
import AppHeader from '@/components/AppHeader.vue'
import AppSidebar from '@/components/AppSidebar.vue'
import GlobalLoadingBar from '@/components/GlobalLoadingBar.vue'
import RouteProgressBar from '@/components/RouteProgressBar.vue'

const auth = useAuthStore()
const { isMobile, isTablet, isDesktop } = useBreakpoint()
const drawerOpen = ref(false)

// 切回平板/桌面或退出登录时关闭抽屉
watch(isMobile, (mobile) => {
  if (!mobile) drawerOpen.value = false
})
watch(() => auth.isLoggedIn, (loggedIn) => {
  if (!loggedIn) drawerOpen.value = false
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
      <main class="app-main" :class="{ 'is-single-column': isMobile }">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </main>
    </div>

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
