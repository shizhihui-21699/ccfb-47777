<template>
  <div v-if="store.optimizeOpen" class="modal-mask" @click.self="store.optimizeOpen = false">
    <div class="modal" role="dialog" aria-label="自动排期参数">
      <div class="modal-head">
        <h2>🎬 自动排期 · 取舍权重</h2>
        <button class="modal-close" @click="store.optimizeOpen = false" aria-label="关闭">×</button>
      </div>
      <div class="modal-body">
        <div class="slider-row">
          <label>
            单日拍摄容量（工时上限）
            <span>
              <input
                class="cap-input"
                type="number" min="6" max="13" step="0.5"
                v-model.number="store.form.dayCapacityHours"
              /> h
            </span>
          </label>
          <div class="hint">超过该工时的场次组合会被判为容量违规；童星另受每日上限约束（9 岁 6h / 12 岁 8h）。</div>
        </div>

        <div class="slider-row" v-for="s in sliders" :key="s.key">
          <label>
            {{ s.label }}
            <span class="val">× {{ store.form[s.key].toFixed(1) }}</span>
          </label>
          <input type="range" min="0" max="2" step="0.1" v-model.number="store.form[s.key]" />
          <div class="hint">{{ s.hint }}</div>
        </div>

        <div class="hint" style="background:#f6f8fb;border-radius:8px;padding:9px 12px">
          默认权重均为 1，即按<b>真实成本口径</b>取舍：每次转场 1.2 万元、剧组每日历日基础运营 3 万元、
          演员按日酬×进组到杀青天数计费（高片酬自动获得最大权重）、雨备缺口 10 万元/h 且超窗有附加成本。
          把某类权重调高，求解器会更优先优化它；调为 0 则弱化该项。
        </div>
      </div>
      <div class="modal-foot">
        <button class="btn" @click="restoreDefaults">恢复推荐默认</button>
        <button class="btn btn-primary" :disabled="store.loading" @click="runOptimize">
          {{ store.loading ? '求解中…' : '开始自动排期' }}
        </button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { store, runOptimize, syncFormFromConfig } from '../store'

const sliders = [
  { key: 'weightTransfer', label: '场景连拍 / 转场成本', hint: '越高越倾向把同一场景的戏压成连续块，减少车队转场与布景拆装。' },
  { key: 'weightActor', label: '主演档期压缩', hint: '越高越倾向把高片酬演员的出场块连成紧凑窗口；日酬越高的演员权重越大。' },
  { key: 'weightBase', label: '总工期 / 剧组日成本', hint: '越高越倾向减少拍摄日与夜戏周转休整间隔，压缩整体日历周期。' },
  { key: 'weightRain', label: '雨天替补保障', hint: '越高越倾向让外景块与雨备内景块交错、配对距离更近，降低雨天停拍风险。' }
]

function restoreDefaults() {
  if (store.project?.config) {
    syncFormFromConfig({
      ...store.project.config,
      dayCapacityHours: 10,
      weightTransfer: 1,
      weightActor: 1,
      weightBase: 1,
      weightRain: 1
    })
  }
}
</script>
