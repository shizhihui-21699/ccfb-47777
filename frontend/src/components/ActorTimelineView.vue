<template>
  <div v-if="schedule">
    <div class="gantt-legend">
      <span class="legend-item"><i class="dot" style="background:linear-gradient(90deg,#c97f1b,#e8a33d);width:14px;height:12px;border-radius:3px"></i> 计费跨度（进组→杀青，按日历天计酬）</span>
      <span class="legend-item"><i class="dot" style="background:rgba(0,0,0,0.28);width:3px;height:12px"></i> 实际拍摄日</span>
      <span class="legend-item"><i class="dot" style="background:repeating-linear-gradient(45deg,rgba(122,90,248,.25),rgba(122,90,248,.25) 3px,rgba(122,90,248,.06) 3px,rgba(122,90,248,.06) 6px);width:14px;height:12px;border:1px dashed var(--violet)"></i> 合约档期窗口</span>
      <span class="legend-item"><i class="dot" style="background:linear-gradient(90deg,#17805a,#2bb883);width:14px;height:12px;border-radius:3px"></i> 童星</span>
    </div>

    <div class="gantt-card">
      <div class="gantt-axis">
        <span
          v-for="t in ticks"
          :key="t.label"
          class="gantt-tick"
          :style="{ left: t.pos + '%' }"
        >{{ t.label }}</span>
      </div>

      <div v-for="span in schedule.actorSpans" :key="span.actorId" class="gantt-row">
        <div class="gantt-label">
          <div class="g-name">
            {{ span.name }}
            <span v-if="span.type === 'CHILD'" style="color:var(--green);font-size:10.5px"> 童星</span>
            <span v-if="windowOf(span.actorId)" style="color:var(--violet);font-size:10.5px"> 档期窗口</span>
          </div>
          <div class="g-meta">{{ span.role }} · {{ moneyWan(span.dailyRate) }}/天 · 工作 {{ span.workDays }} 天</div>
        </div>
        <div class="gantt-track">
          <div
            v-if="windowOf(span.actorId)"
            class="gantt-window"
            :style="windowStyle(span.actorId)"
            :title="windowTitle(span.actorId)"
          ></div>
          <div
            class="gantt-bar"
            :class="{ child: span.type === 'CHILD', lead2: span.dailyRate >= 30000 && span.type !== 'CHILD' }"
            :style="barStyle(span)"
            :title="`${span.name}：${span.firstDate} 进组 ~ ${span.lastDate} 杀青，计费 ${span.paidDays} 天，成本 ${moneyWan(span.cost)} 元`"
          >
            {{ span.paidDays }}天 · {{ moneyWan(span.cost) }}
          </div>
          <span
            v-for="(off, i) in workOffsets[span.actorId] || []"
            :key="'w' + i"
            class="gantt-workdot"
            :style="{ left: ((off + 0.5) / calendarDays * 100) + '%' }"
          ></span>
        </div>
      </div>
    </div>

    <div class="gantt-card cost-rank">
      <h3 style="margin:0 0 12px;font-size:15px">演员计酬成本排行（日酬 × 计费跨度）</h3>
      <div v-for="span in topCosts" :key="span.actorId" class="cost-row">
        <span class="c-name">{{ span.name }} <span style="color:var(--ink-3);font-weight:400">· {{ moneyWan(span.dailyRate) }}/天</span></span>
        <span class="cost-track"><i class="cost-fill" :style="{ width: (span.cost / maxCost * 100) + '%' }"></i></span>
        <span class="cost-val">{{ moneyWan(span.cost) }} 元 · {{ span.paidDays }}天</span>
      </div>
    </div>
  </div>
  <div v-else class="empty-state">加载中…</div>
</template>

<script setup>
import { computed } from 'vue'
import { store } from '../store'
import { moneyWan, dateOffset } from '../labels'

const schedule = computed(() => store.schedule)
const calendarDays = computed(() => schedule.value?.metrics.calendarDays || 1)
const startDate = computed(() => schedule.value?.startDate)

const ticks = computed(() => {
  const total = calendarDays.value
  const step = Math.max(10, Math.round(total / 8 / 5) * 5)
  const out = []
  for (let off = 0; off <= total; off += step) {
    const d = new Date(startDate.value + 'T00:00:00')
    d.setDate(d.getDate() + off)
    out.push({ pos: (off / total) * 100, label: `${d.getMonth() + 1}/${d.getDate()}` })
  }
  return out
})

function pct(off) {
  return (off / calendarDays.value) * 100
}
function barStyle(span) {
  const left = dateOffset(span.firstDate, startDate.value)
  const right = dateOffset(span.lastDate, startDate.value) + 1
  return { left: pct(left) + '%', width: Math.max(1.2, pct(right - left)) + '%' }
}

const actorWindow = computed(() => {
  const map = {}
  for (const a of store.project?.actors ?? []) {
    if (a.availableFrom || a.availableTo) map[a.id] = a
  }
  return map
})
function windowOf(id) {
  return actorWindow.value[id] || null
}
function windowStyle(id) {
  const a = actorWindow.value[id]
  const from = a.availableFrom ? dateOffset(a.availableFrom, startDate.value) : 0
  const to = a.availableTo ? dateOffset(a.availableTo, startDate.value) + 1 : calendarDays.value
  const l = Math.max(0, from)
  const r = Math.min(calendarDays.value, to)
  return { left: pct(l) + '%', width: Math.max(0.5, pct(r - l)) + '%' }
}
function windowTitle(id) {
  const a = actorWindow.value[id]
  return `${a.name} 合约档期窗口：${a.availableFrom ?? '不限'} ~ ${a.availableTo ?? '不限'}`
}

// 每个演员实际拍摄日的日历偏移（点阵）
const workOffsets = computed(() => {
  const map = {}
  for (const d of schedule.value?.days ?? []) {
    const off = dateOffset(d.date, startDate.value)
    const ids = new Set()
    for (const sid of d.sceneIds) {
      const s = store.project?.scenes.find((x) => x.id === sid)
      s?.castIds.forEach((id) => ids.add(id))
    }
    ids.forEach((id) => {
      if (!map[id]) map[id] = []
      map[id].push(off)
    })
  }
  return map
})

const topCosts = computed(() => (schedule.value?.actorSpans ?? []).slice(0, 12))
const maxCost = computed(() => Math.max(1, ...(schedule.value?.actorSpans ?? []).map((a) => a.cost)))
</script>
