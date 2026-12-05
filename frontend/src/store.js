import { reactive } from 'vue'
import { api } from './api'

/**
 * 全局轻量状态（不引入 Pinia，应用规模足够）。
 * 后端每次操作都返回完整 ScheduleView，前端整体替换即可保证看板/通告单/甘特一致。
 */
export const store = reactive({
  project: null,
  schedule: null,
  loading: false,
  actioning: false,
  error: '',
  toast: '',
  tab: 'board', // board | callsheet | actors | strategy
  callSheetDay: 0,
  optimizeOpen: false,
  // 自动排期参数（与后端 OptimizeConfig 的可调子集对应）
  form: {
    dayCapacityHours: 10,
    weightTransfer: 1,
    weightActor: 1,
    weightBase: 1,
    weightRain: 1
  },
  dragSceneId: null
})

let toastTimer = null
export function toast(message) {
  store.toast = message || ''
  if (toastTimer) clearTimeout(toastTimer)
  toastTimer = setTimeout(() => {
    store.toast = ''
  }, 4600)
}

export function actorById(id) {
  return store.project?.actors.find((a) => a.id === id)
}
export function locationById(id) {
  return store.project?.locations.find((l) => l.id === id)
}
export function sceneById(id) {
  return store.project?.scenes.find((s) => s.id === id)
}

export async function bootstrap() {
  const [project, schedule] = await Promise.all([api.project(), api.schedule()])
  store.project = project
  store.schedule = schedule
  syncFormFromConfig(project.config)
}

export function syncFormFromConfig(cfg) {
  if (!cfg) return
  store.form.dayCapacityHours = cfg.dayCapacityHours
  store.form.weightTransfer = cfg.weightTransfer
  store.form.weightActor = cfg.weightActor
  store.form.weightBase = cfg.weightBase
  store.form.weightRain = cfg.weightRain
}

export async function runOptimize() {
  store.loading = true
  store.error = ''
  try {
    const payload = {
      dayCapacityHours: Number(store.form.dayCapacityHours),
      weightTransfer: Number(store.form.weightTransfer),
      weightActor: Number(store.form.weightActor),
      weightBase: Number(store.form.weightBase),
      weightRain: Number(store.form.weightRain)
    }
    store.schedule = await api.optimize(payload)
    syncFormFromConfig(store.schedule.config)
    store.optimizeOpen = false
    store.tab = 'board'
    toast(store.schedule.message || '自动排期完成')
  } catch (e) {
    store.error = e.message
    toast('自动排期失败：' + e.message)
  } finally {
    store.loading = false
  }
}

export async function resetSchedule() {
  store.actioning = true
  try {
    store.schedule = await api.reset()
    syncFormFromConfig(store.schedule.config)
    toast(store.schedule.message || '已恢复默认最优排期')
  } catch (e) {
    toast('重置失败：' + e.message)
  } finally {
    store.actioning = false
  }
}

export async function moveScene(sceneId, targetDayIndex, position) {
  store.actioning = true
  try {
    store.schedule = await api.moveScene({ sceneId, targetDayIndex, position })
    toast(store.schedule.message || '已移动场次')
  } catch (e) {
    toast('移动失败：' + e.message)
  } finally {
    store.actioning = false
    store.dragSceneId = null
  }
}

export async function rainSwap(dayIndex) {
  store.actioning = true
  try {
    store.schedule = await api.rainSwap(dayIndex)
    toast(store.schedule.message || '已应用雨天预案')
  } catch (e) {
    toast('雨备调换失败：' + e.message)
  } finally {
    store.actioning = false
  }
}
