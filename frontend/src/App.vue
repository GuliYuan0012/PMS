<script setup>
import { useAuthStore } from '@/stores/auth'
import AppHeader from '@/components/AppHeader.vue'
import AppSidebar from '@/components/AppSidebar.vue'

const auth = useAuthStore()
</script>

<template>
  <div class="app-shell">
    <AppHeader />
    <div class="app-body">
      <AppSidebar v-if="auth.isLoggedIn" />
      <main class="app-main">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </main>
    </div>
  </div>
</template>

<style>
* { box-sizing: border-box; }

.app-shell { min-height: 100vh; }

.app-body {
  display: flex;
  align-items: flex-start;
  min-height: calc(100vh - 62px);
}

.app-main {
  flex: 1;
  min-width: 0;
  padding: 24px 28px 56px;
  max-width: 1240px;
}

.fade-enter-active, .fade-leave-active { transition: opacity 0.18s ease, transform 0.18s ease; }
.fade-enter-from { opacity: 0; transform: translateY(6px); }
.fade-leave-to { opacity: 0; }

@media (max-width: 760px) {
  .app-body { flex-direction: column; }
  .app-main { padding: 16px 12px 40px; width: 100%; }
}
</style>
