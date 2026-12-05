<template>
  <section
    class="day-column"
    :class="{ 'has-error': errorCount > 0, 'drag-over': dragOver }"
    @dragover.prevent="onColumnDragOver"
    @dragleave="onDragLeave"
    @drop.prevent="onColumnDrop"
  >
    <header class="day-header" @click="openSheet" title="点击查看/打印当日通告单">
      <div class="day-title-row">
        <span class="day-num">D{{ day.index + 1 }}</span>
        <span class="day-date">{{ day.date.slice(5) }} {{ day.weekday }}</span>
        <span class="call-badge" :class="day.callKind === 'LATE' ? 'late' : 'early'">
          {{ CALL_KIND_LABEL[day.callKind] }} {{ day.crewCallTime }}
        </span>
      </div>
      <div class="day-loc">{{ day.locationName }}</div>
      <div class="day-zone">{{ day.zone }} · {{ IN_OUT_LABEL[day.primaryInOut] }}</div>
      <span v-if="day.gapAfter > 0" class="day-gap-chip">夜戏后次日休整 1 天</span>
    </header>

    <div
      ref="bodyRef"
      class="day-body"
      @dragover.prevent="onBodyDragOver"
      @drop.prevent="onBodyDrop"
    >
      <div v-for="(sid, i) in day.sceneIds" :key="sid">
        <div v-if="dropIndex === i && store.dragSceneId" class="drop-indicator"></div>
        <SceneStrip
          :scene="sceneById(sid)"
          :column-location-id="day.locationId"
          :dimmed="isDimmed(sid)"
        />
      </div>
      <div v-if="dropIndex === day.sceneIds.length && store.dragSceneId" class="drop-indicator"></div>
    </div>

    <footer class="day-footer">
      <div class="hours-bar">
        <i :class="{ over: day.totalHours > capacity }" :style="{ width: pct + '%' }"></i>
      </div>
      <div class="hours-line">
        <span>工时 {{ day.totalHours }}h / {{ capacity }}h</span>
        <span>{{ day.sceneIds.length }} 场</span>
      </div>

      <div v-if="day.rainPlan" class="rain-box" :class="rainClass">
        <div class="rain-title">
          <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4">
            <path d="M16 13a4 4 0 1 0-8 0M8 13a5 5 0 0 1 9.6-2M7 17l-1 2M12 17l-1 2M17 17l-1 2"/>
          </svg>
          {{ RAIN_STATUS_LABEL[day.rainPlan.status] }}
          <span v-if="!day.rainPlan.selfCover">· 距 {{ day.rainPlan.distance }} 日</span>
        </div>
        <div class="rain-detail">
          <template v-if="day.rainPlan.selfCover">当日内景 {{ day.rainPlan.coverHours }}h 可直接顶替外景 {{ day.rainPlan.extHours }}h</template>
          <template v-else>
            第 {{ day.rainPlan.coverDayIndex + 1 }} 日「{{ day.rainPlan.coverLocationName }}」
            {{ day.rainPlan.coverDate }} 内景 {{ day.rainPlan.coverHours }}h（外景需求 {{ day.rainPlan.extHours }}h）
          </template>
        </div>
        <button
          v-if="day.rainPlan.status !== 'UNCOVERED' && !day.rainPlan.selfCover"
          class="rain-btn"
          :disabled="store.actioning"
          @click.stop="rainSwap(day.index)"
        >
          应用雨备 · 两日互换
        </button>
      </div>

      <div v-if="dayIssues.length" class="day-issues">
        <div
          v-for="(v, i) in dayIssues"
          :key="i"
          class="issue-line"
          :class="v.severity === 'ERROR' ? 'error' : 'warn'"
          :title="v.message"
        >
          {{ VIOLATION_LABEL[v.type] }}：{{ v.message }}
        </div>
      </div>
    </footer>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import SceneStrip from './SceneStrip.vue'
import { store, sceneById, rainSwap, moveScene } from '../store'
import { CALL_KIND_LABEL, IN_OUT_LABEL, RAIN_STATUS_LABEL, VIOLATION_LABEL } from '../labels'

const props = defineProps({
  day: { type: Object, required: true },
  capacity: { type: Number, default: 10 },
  filter: { type: String, default: 'all' },
  search: { type: String, default: '' }
})

const bodyRef = ref(null)
const dropIndex = ref(-1)
const dragOver = ref(false)

const pct = computed(() => Math.min(100, Math.round((props.day.totalHours / props.capacity) * 100)))
const dayIssues = computed(() =>
  store.schedule.violations.filter((v) => v.dayIndex === props.day.index)
)
const errorCount = computed(() => dayIssues.value.filter((v) => v.severity === 'ERROR').length)
const rainClass = computed(() => {
  const st = props.day.rainPlan?.status
  return st === 'PARTIAL' ? 'partial' : st === 'UNCOVERED' ? 'uncovered' : ''
})

function openSheet() {
  store.callSheetDay = props.day.index
  store.tab = 'callsheet'
}

function isDimmed(sid) {
  if (props.filter === 'all' && !props.search) return false
  const s = sceneById(sid)
  if (!s) return false
  if (props.search) {
    const q = props.search.trim().toLowerCase()
    const hay = `${s.scriptNo} ${s.title} ${s.id} ${s.castIds.map((id) => store.project.actors.find((a) => a.id === id)?.name ?? '').join(' ')}`.toLowerCase()
    if (!hay.includes(q)) return true
  }
  if (props.filter === 'ext' && s.inOut !== 'EXTERIOR') return true
  if (props.filter === 'night' && s.timeOfDay !== 'NIGHT') return true
  if (props.filter === 'issues') {
    const dayHasIssue = dayIssues.value.length > 0
    if (!dayHasIssue) return true
  }
  return false
}

function indexFromEvent(e) {
  const body = bodyRef.value
  if (!body) return props.day.sceneIds.length
  const strips = Array.from(body.querySelectorAll('.scene-strip'))
  const y = e.clientY
  for (let i = 0; i < strips.length; i++) {
    const r = strips[i].getBoundingClientRect()
    if (y < r.top + r.height / 2) return i
  }
  return strips.length
}

function onBodyDragOver(e) {
  e.preventDefault()
  e.dataTransfer.dropEffect = 'move'
  dragOver.value = true
  dropIndex.value = indexFromEvent(e)
}
function onColumnDragOver(e) {
  // 列头/页脚区域也允许放置（追加）
  if (e.target.closest('.day-body')) return
  e.preventDefault()
  dragOver.value = true
  dropIndex.value = props.day.sceneIds.length
}
function onDragLeave(e) {
  if (!e.currentTarget.contains(e.relatedTarget)) {
    dragOver.value = false
    dropIndex.value = -1
  }
}
async function onBodyDrop(e) {
  e.preventDefault()
  const sceneId = e.dataTransfer.getData('text/plain') || store.dragSceneId
  const idx = dropIndex.value >= 0 ? dropIndex.value : props.day.sceneIds.length
  resetDrag()
  if (sceneId) {
    await moveScene(sceneId, props.day.index, idx)
  }
}
async function onColumnDrop(e) {
  if (e.target.closest('.day-body')) return // 由 body 处理
  e.preventDefault()
  const sceneId = e.dataTransfer.getData('text/plain') || store.dragSceneId
  resetDrag()
  if (sceneId) {
    await moveScene(sceneId, props.day.index, props.day.sceneIds.length)
  }
}
function resetDrag() {
  dragOver.value = false
  dropIndex.value = -1
  store.dragSceneId = null
}
</script>
