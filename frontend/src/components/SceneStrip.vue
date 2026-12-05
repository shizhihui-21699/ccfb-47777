<template>
  <div
    class="scene-strip"
    :class="[
      'kind-' + scene.inOut.toLowerCase(),
      { dragging: store.dragSceneId === scene.id, dimmed: dimmed }
    ]"
    draggable="true"
    :title="stripTitle"
    @dragstart="onDragStart"
    @dragend="onDragEnd"
  >
    <div class="strip-top">
      <span class="script-no">场{{ scene.scriptNo }}</span>
      <span class="strip-title">{{ scene.title }}</span>
    </div>

    <div class="tag-row">
      <span class="tag" :class="scene.inOut === 'EXTERIOR' ? 'ext' : 'int'">
        {{ IN_OUT_LABEL[scene.inOut] }}
      </span>
      <span class="tag" :class="scene.timeOfDay === 'NIGHT' ? 'night' : 'day'">
        {{ TIME_LABEL[scene.timeOfDay] }}
      </span>
      <span v-if="hasChild" class="tag child">童星</span>
      <span v-if="scene.rainCover" class="tag rain">雨备内景</span>
      <span v-if="mismatch" class="tag warn">场景不符</span>
    </div>

    <div class="strip-meta">
      <span class="strip-hours">{{ scene.hours }}h</span>
      <span>{{ scene.pages }}页</span>
      <span v-if="loc" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap">{{ loc.name }}</span>
    </div>

    <div class="cast-chips">
      <span
        v-for="a in shownCast"
        :key="a.id"
        class="cast-chip"
        :class="{ 'child-chip': a.type === 'CHILD' }"
        :title="`${a.name}（${a.role}）${a.dailyRate ? ' · 日酬 ' + a.dailyRate + ' 元' : ''}`"
      >
        <span class="cast-avatar" :style="{ background: avatarColor(a.id) }">{{ a.name.slice(0, 1) }}</span>
        {{ a.name }}
      </span>
      <span v-if="scene.castIds.length > 4" class="cast-more">+{{ scene.castIds.length - 4 }}</span>
    </div>

    <select
      class="strip-move"
      :value="''"
      @change="onMoveSelect($event)"
      title="移动到其他拍摄日（拖拽的备用方式）"
    >
      <option value="" disabled>移动到…</option>
      <option v-for="d in store.schedule.days" :key="d.index" :value="d.index">
        第{{ d.index + 1 }}日 · {{ shortLoc(d.locationName) }}
      </option>
      <option value="new">＋ 新建拍摄日</option>
    </select>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { store, actorById, locationById, moveScene } from '../store'
import { IN_OUT_LABEL, TIME_LABEL } from '../labels'

const props = defineProps({
  scene: { type: Object, required: true },
  dimmed: { type: Boolean, default: false },
  columnLocationId: { type: String, default: null }
})

const castActors = computed(() => props.scene.castIds.map(actorById).filter(Boolean))
const shownCast = computed(() => castActors.value.slice(0, 4))
const hasChild = computed(() => castActors.value.some((a) => a.type === 'CHILD'))
const loc = computed(() => locationById(props.scene.locationId))
const mismatch = computed(
  () => props.columnLocationId && props.scene.locationId !== props.columnLocationId
)
const stripTitle = computed(() => {
  const names = castActors.value.map((a) => a.name).join('、')
  return `剧本场号 ${props.scene.scriptNo}｜${props.scene.title}\n场景：${loc.value?.name ?? props.scene.locationId}\n` +
    `${IN_OUT_LABEL[props.scene.inOut]} · ${TIME_LABEL[props.scene.timeOfDay]} · 预估 ${props.scene.hours}h / ${props.scene.pages} 页\n` +
    `演员：${names}${props.scene.note ? '\n备注：' + props.scene.note : ''}`
})

const PALETTE = ['#2f6fed', '#7a5af8', '#1f9d6b', '#e07b2a', '#d64545', '#0e9594', '#b04a9f', '#5b6b8c']
function avatarColor(id) {
  let h = 0
  for (const ch of String(id)) h = (h * 31 + ch.charCodeAt(0)) >>> 0
  return PALETTE[h % PALETTE.length]
}
function shortLoc(name) {
  return name && name.length > 9 ? name.slice(0, 9) + '…' : name
}

function onDragStart(e) {
  store.dragSceneId = props.scene.id
  e.dataTransfer.effectAllowed = 'move'
  e.dataTransfer.setData('text/plain', props.scene.id)
}
function onDragEnd() {
  store.dragSceneId = null
}
async function onMoveSelect(e) {
  const val = e.target.value
  if (val === '' || val == null) return
  const target = val === 'new' ? -1 : Number(val)
  await moveScene(props.scene.id, target, null)
  e.target.value = ''
}
</script>
