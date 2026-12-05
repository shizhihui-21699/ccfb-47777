<template>
  <div>
    <div class="board-toolbar">
      <div class="legend">
        <span class="legend-item"><i class="dot" style="background:var(--blue)"></i>外景</span>
        <span class="legend-item"><i class="dot" style="background:var(--violet)"></i>内景</span>
        <span class="legend-item"><i class="dot" style="background:var(--day)"></i>日戏</span>
        <span class="legend-item"><i class="dot" style="background:var(--night)"></i>夜戏</span>
        <span class="legend-item"><i class="dot" style="background:var(--green)"></i>童星</span>
        <span class="legend-item"><i class="dot" style="background:#0369a1"></i>雨备内景</span>
      </div>
      <div class="filter-chips">
        <button
          v-for="f in filters"
          :key="f.key"
          class="chip"
          :class="{ active: filter === f.key }"
          @click="filter = f.key"
        >
          {{ f.label }}
        </button>
        <input v-model="search" class="search-box" placeholder="搜索场号/标题/演员…" />
      </div>
    </div>

    <div class="board-scroll">
      <div class="board-track">
        <DayColumn
          v-for="day in store.schedule.days"
          :key="day.index"
          :day="day"
          :capacity="store.schedule.config.dayCapacityHours"
          :filter="filter"
          :search="search"
        />

        <div
          class="new-day-zone"
          :class="{ 'drag-over': newDayOver }"
          @dragover.prevent="newDayOver = true"
          @dragleave="newDayOver = false"
          @drop.prevent="onNewDayDrop"
        >
          <div>
            <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" style="margin:0 auto 6px;display:block">
              <path d="M12 5v14M5 12h14" stroke-linecap="round"/>
            </svg>
            拖场次到此处<br />新建拍摄日
          </div>
        </div>
      </div>
    </div>
    <p class="board-hint">
      操作：拖动场次条到任意日列（可插入到日序列任意位置），或用场次条底部的“移动到…”下拉框；点击日列标题可打开当日通告单。
      所有移动都会由后端按同一套约束实时重算，违规会以红/黄条标注。
    </p>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import DayColumn from './DayColumn.vue'
import { store, moveScene } from '../store'

const filter = ref('all')
const search = ref('')
const newDayOver = ref(false)

const filters = [
  { key: 'all', label: '全部' },
  { key: 'ext', label: '外景日' },
  { key: 'night', label: '夜戏日' },
  { key: 'issues', label: '问题日' }
]

async function onNewDayDrop(e) {
  e.preventDefault()
  newDayOver.value = false
  const sceneId = e.dataTransfer.getData('text/plain') || store.dragSceneId
  store.dragSceneId = null
  if (sceneId) {
    await moveScene(sceneId, -1, null)
  }
}
</script>
