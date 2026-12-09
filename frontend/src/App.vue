<script setup>
import AppHeader from '@/components/AppHeader.vue'
</script>

<template>
  <div class="app-shell">
    <AppHeader />
    <main class="app-main">
      <router-view v-slot="{ Component }">
        <transition name="fade" mode="out-in">
          <component :is="Component" />
        </transition>
      </router-view>
    </main>
  </div>
</template>

<style>
* { box-sizing: border-box; }

.app-shell { min-height: 100vh; }

.app-main {
  padding: 28px 24px 56px;
  max-width: 1200px;
  margin: 0 auto;
}

.fade-enter-active, .fade-leave-active { transition: opacity 0.18s ease, transform 0.18s ease; }
.fade-enter-from { opacity: 0; transform: translateY(6px); }
.fade-leave-to { opacity: 0; }

@media (max-width: 720px) {
  .app-main { padding: 16px 12px 40px; }
}
</style>