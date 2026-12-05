// 枚举/字段的中文展示与配色辅助。
export const IN_OUT_LABEL = { INTERIOR: '内景', EXTERIOR: '外景' }
export const TIME_LABEL = { DAY: '日戏', NIGHT: '夜戏' }
export const CALL_KIND_LABEL = { EARLY: '早班', LATE: '晚班' }
export const RAIN_STATUS_LABEL = {
  COVERED: '雨备已落实',
  PARTIAL: '雨备工时不足',
  UNCOVERED: '无雨备'
}
export const VIOLATION_LABEL = {
  CAPACITY: '日容量超限',
  CHILD_HOURS: '童星工时超限',
  CHILD_NIGHT: '童星夜戏',
  ACTOR_WINDOW: '演员档期冲突',
  RAIN_UNCOVERED: '雨天替补缺失',
  RAIN_FAR: '雨备距离过远',
  LOCATION_MISMATCH: '场景不一致',
  INCOMPLETE: '场次分配不完整',
  NIGHT_TURNAROUND: '夜戏周转不足'
}

export function moneyWan(yuan) {
  if (yuan == null) return '—'
  return (yuan / 10000).toFixed(1) + ' 万'
}

export function dateOffset(dateStr, startStr) {
  const ms = Date.parse(dateStr + 'T00:00:00') - Date.parse(startStr + 'T00:00:00')
  return Math.round(ms / 86400000)
}

export function weekdayOf(dateStr) {
  return ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][new Date(dateStr + 'T00:00:00').getDay()]
}
