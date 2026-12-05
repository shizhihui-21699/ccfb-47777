<template>
  <div>
    <header class="app-header">
      <div class="header-row">
        <div class="brand">
          <div class="brand-mark" aria-hidden="true">
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M2 8h20v11a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V8z"/>
              <path d="M2 8l2.5-4h3L6 8M10 4h3L11 8M18 4h3l1 4"/>
              <path d="M7 13h4M7 16h7"/>
            </svg>
          </div>
          <div style="min-width:0">
            <h1>{{ store.project ? store.project.title + ' · 拍摄通告排期' : '拍摄通告单排期系统' }}</h1>
            <div class="sub">Java Spring Boot 自动排期 × Vue 3 场次条拖拽 · 同场景连拍 / 主演档期压缩 / 童星工时 / 夜戏周转 / 雨天替补</div>
          </div>
        </div>
        <div class="header-spacer"></div>
        <div class="header-actions">
          <button class="btn btn-ghost" :disabled="store.loading || store.actioning" @click="onReset">
            ↺ 恢复最优排期
          </button>
          <button class="btn btn-primary" :disabled="store.loading || store.actioning" @click="store.optimizeOpen = true">
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round">
              <path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M18.4 5.6l-2.1 2.1M7.7 16.3l-2.1 2.1"/>
              <circle cx="12" cy="12" r="3.2"/>
            </svg>
            自动排期 / 调权重
          </button>
        </div>
      </div>
      <nav class="nav-tabs">
        <button
          v-for="t in tabs"
          :key="t.key"
          class="nav-tab"
          :class="{ active: store.tab === t.key }"
          @click="store.tab = t.key"
        >
          {{ t.label }}
          <span v-if="t.key === 'board' && errorCount > 0" class="tab-badge">{{ errorCount }}</span>
        </button>
      </nav>
    </header>

    <main>
      <MetricsBar v-if="store.schedule && store.tab !== 'callsheet'" />
      <BoardView v-if="store.tab === 'board' && store.schedule" />
      <CallSheetView v-else-if="store.tab === 'callsheet' && store.schedule" />
      <ActorTimelineView v-else-if="store.tab === 'actors' && store.schedule" />
      <StrategyView v-else-if="store.tab === 'strategy'" />
      <div v-if="!store.schedule" class="empty-state">
        <div class="spinner" style="margin:0 auto 14px"></div>
        正在从后端加载项目数据与推荐排期…<br />
        <span style="font-size:12px">若长时间无响应，请先启动 backend（mvn spring-boot:run，:8080）</span>
      </div>
    </main>

    <OptimizeDialog />

    <div v-if="store.toast" class="app-toast">{{ store.toast }}</div>

    <div v-if="store.loading" class="loading-overlay">
      <div class="loading-box">
        <div class="spinner"></div>
        <div class="lt">后端正在自动求解整部戏的拍摄顺序…</div>
        <div class="ls">贪心插入定块序 → 邻域搜索 → 约束校验与雨备配对，约 2~4 秒</div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted } from 'vue'
import { store, bootstrap, resetSchedule } from './store'
import MetricsBar from './components/MetricsBar.vue'
import BoardView from './components/BoardView.vue'
import CallSheetView from './components/CallSheetView.vue'
import ActorTimelineView from './components/ActorTimelineView.vue'
import StrategyView from './components/StrategyView.vue'
import OptimizeDialog from './components/OptimizeDialog.vue'

const tabs = [
  { key: 'board', label: '排期看板' },
  { key: 'callsheet', label: '通告单' },
  { key: 'actors', label: '演员档期' },
  { key: 'strategy', label: '调度策略' }
]

const errorCount = computed(() => store.schedule?.metrics?.errorCount ?? 0)

onMounted(() => {
  bootstrap().catch((e) => {
    store.error = e.message || '加载失败'
  })
})

function onReset() {
  resetSchedule()
}
</script>
