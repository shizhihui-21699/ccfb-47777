<template>
  <div v-if="day">
    <div class="callsheet-toolbar no-print">
      <button class="btn btn-sm" @click="shiftDay(-1)" :disabled="store.callSheetDay <= 0">← 上一日</button>
      <select :value="store.callSheetDay" @change="onSelect">
        <option v-for="d in store.schedule.days" :key="d.index" :value="d.index">
          第 {{ d.index + 1 }} 拍摄日 · {{ d.date }} {{ d.weekday }} · {{ d.locationName }}
        </option>
      </select>
      <button
        class="btn btn-sm"
        @click="shiftDay(1)"
        :disabled="store.callSheetDay >= store.schedule.days.length - 1"
      >下一日 →</button>
      <button class="btn btn-primary btn-sm print-btn" @click="printSheet">🖨 打印 / 存 PDF</button>
    </div>

    <div class="call-sheet print-area">
      <div class="cs-head">
        <div class="cs-title">通 告 单</div>
        <div class="cs-project">{{ store.project.title }} · 拍摄通告单（CALL SHEET）</div>
        <div class="cs-no">
          第 {{ day.index + 1 }} / {{ store.schedule.days.length }} 拍摄日　·
          开拍日期 {{ day.date }}（{{ day.weekday }}）　·　排期起始 {{ store.schedule.startDate }}
        </div>
      </div>

      <div class="cs-grid">
        <div class="cs-field"><span class="k">拍摄场景：</span>{{ day.locationName }}</div>
        <div class="cs-field"><span class="k">所属区域：</span>{{ day.zone }}</div>
        <div class="cs-field"><span class="k">场景类型：</span>{{ IN_OUT_LABEL[day.primaryInOut] }}</div>
        <div class="cs-field"><span class="k">班次：</span>{{ CALL_KIND_LABEL[day.callKind] }}</div>
        <div class="cs-field"><span class="k">剧组集合：</span><b>{{ day.crewCallTime }}</b></div>
        <div class="cs-field"><span class="k">预计开拍：</span>{{ firstStart }}</div>
        <div class="cs-field"><span class="k">预计收工：</span>{{ lastEnd }}</div>
        <div class="cs-field"><span class="k">当日工时：</span>{{ day.totalHours }}h</div>
        <div class="cs-field" v-if="location"><span class="k">地址：</span>{{ location.address }}</div>
        <div class="cs-field" v-if="day.gapAfter > 0">
          <span class="k">周转安排：</span>夜戏晚收，次日休整 1 天
        </div>
      </div>

      <div v-if="day.rainPlan" class="cs-rain">
        <b>☔ 雨天预案（{{ RAIN_STATUS_LABEL[day.rainPlan.status] }}）：</b>
        <template v-if="day.rainPlan.selfCover">
          当日已排内景戏 {{ day.rainPlan.coverHours }}h，遇雨可直接转拍内景。
        </template>
        <template v-else>
          若当日遇雨，启用第 <b>{{ day.rainPlan.coverDayIndex + 1 }}</b> 拍摄日
          （{{ day.rainPlan.coverDate }} {{ day.rainPlan.coverLocationName }}，
          雨备内景 {{ day.rainPlan.coverHours }}h）的内景戏顶替本日主外景
          {{ day.rainPlan.extHours }}h；两日内容整版互换，由统筹在看板一键执行。
        </template>
      </div>

      <div class="cs-section-title">一、当日拍摄场次（按拍摄顺序）</div>
      <table class="cs-table">
        <thead>
          <tr>
            <th class="num" style="width:42px">顺序</th>
            <th class="num" style="width:64px">剧本场号</th>
            <th>场次内容</th>
            <th style="width:150px">场景</th>
            <th class="num" style="width:74px">内外/日夜</th>
            <th class="num" style="width:70px">时间轴</th>
            <th style="width:200px">出场演员</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(sid, i) in day.sceneIds" :key="sid" :class="{ 'night-row': scene(sid)?.timeOfDay === 'NIGHT' }">
            <td class="num">{{ i + 1 }}</td>
            <td class="num">第 {{ scene(sid)?.scriptNo }} 场</td>
            <td>{{ scene(sid)?.title }}<span v-if="scene(sid)?.note" style="color:#8a6d3b">（{{ scene(sid).note }}）</span></td>
            <td>{{ locationName(scene(sid)?.locationId) }}</td>
            <td class="num">
              {{ IN_OUT_LABEL[scene(sid)?.inOut] }} / {{ TIME_LABEL[scene(sid)?.timeOfDay] }}
            </td>
            <td class="num" style="font-family:var(--mono);font-size:11.5px">
              {{ timing(sid)?.startTime }}–{{ timing(sid)?.endTime }}
            </td>
            <td>{{ castNames(scene(sid)) }}</td>
          </tr>
        </tbody>
      </table>

      <div class="cs-section-title">二、演员呼叫时间（按各自首场戏倒推化妆）</div>
      <table class="cs-table">
        <thead>
          <tr>
            <th style="width:110px">演员</th>
            <th>角色</th>
            <th class="num" style="width:90px">呼叫时间</th>
            <th class="num" style="width:110px">首场（剧本场号）</th>
            <th class="num" style="width:150px">当日工时 / 上限</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="ac in day.actorCalls" :key="ac.actorId">
            <td><b>{{ ac.name }}</b><span v-if="ac.capHours" style="color:var(--green);font-size:11px"> ·童星</span></td>
            <td>{{ ac.role }}</td>
            <td class="num" style="font-family:var(--mono)"><b>{{ ac.callTime }}</b></td>
            <td class="num">第 {{ ac.firstScriptNo }} 场</td>
            <td class="num">
              {{ ac.plannedHours }}h
              <span v-if="ac.capHours" :style="{ color: ac.plannedHours > ac.capHours ? 'var(--red)' : 'var(--green)' }">
                / 上限 {{ ac.capHours }}h
              </span>
            </td>
          </tr>
        </tbody>
      </table>

      <div class="cs-section-title">三、统筹备注</div>
      <div class="cs-notes">
        <div v-for="(n, i) in day.notes" :key="i">· {{ n }}</div>
        <div v-if="!day.notes.length">· 无特殊备注。</div>
        <div v-for="v in dayViolations" :key="'v' + v.type" :style="{ color: v.severity === 'ERROR' ? '#b3261e' : '#9a5413', fontWeight: 700 }">
          · 【{{ VIOLATION_LABEL[v.type] }}】{{ v.message }}
        </div>
      </div>

      <div class="cs-sign">
        <span>制片主任签字</span>
        <span>导演签字</span>
        <span>统筹签字</span>
      </div>
    </div>
  </div>
  <div v-else class="empty-state">暂无通告单数据</div>
</template>

<script setup>
import { computed } from 'vue'
import { store, sceneById, locationById } from '../store'
import {
  IN_OUT_LABEL, TIME_LABEL, CALL_KIND_LABEL, RAIN_STATUS_LABEL, VIOLATION_LABEL
} from '../labels'

const day = computed(() => store.schedule?.days[store.callSheetDay] || null)
const location = computed(() => locationById(day.value?.locationId))
const firstStart = computed(() => day.value?.timeline?.[0]?.startTime ?? '—')
const lastEnd = computed(() => {
  const t = day.value?.timeline
  return t && t.length ? t[t.length - 1].endTime : '—'
})
const dayViolations = computed(() =>
  store.schedule?.violations.filter((v) => v.dayIndex === store.callSheetDay) ?? []
)

function scene(id) {
  return sceneById(id)
}
function locationName(id) {
  return locationById(id)?.name ?? id
}
function timing(sid) {
  return day.value?.timeline.find((t) => t.sceneId === sid)
}
function castNames(s) {
  if (!s) return ''
  return s.castIds.map((id) => store.project.actors.find((a) => a.id === id)?.name ?? id).join('、')
}
function onSelect(e) {
  store.callSheetDay = Number(e.target.value)
}
function shiftDay(delta) {
  const next = store.callSheetDay + delta
  if (next >= 0 && next < store.schedule.days.length) store.callSheetDay = next
}
function printSheet() {
  window.print()
}
</script>
