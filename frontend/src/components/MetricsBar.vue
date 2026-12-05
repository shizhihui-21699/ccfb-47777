<template>
  <div>
    <div class="metrics-grid">
      <div class="metric-card">
        <div class="m-label">剧本场次</div>
        <div class="m-value">{{ m.sceneCount }}<span class="m-unit">场</span></div>
        <div class="m-sub">{{ project.actors.length }} 名演员 · {{ project.locations.length }} 个场景</div>
      </div>
      <div class="metric-card accent-blue">
        <div class="m-label">拍摄日</div>
        <div class="m-value">{{ m.dayCount }}<span class="m-unit">天</span></div>
        <div class="m-sub">日历跨度 {{ m.calendarDays }} 天</div>
      </div>
      <div class="metric-card accent-amber">
        <div class="m-label">场景转场</div>
        <div class="m-value">{{ m.transferCount }}<span class="m-unit">次</span></div>
        <div class="m-sub">同场景连拍的理论下界 {{ project.locations.length - 1 }} 次</div>
      </div>
      <div class="metric-card">
        <div class="m-label">夜戏日 / 周转休整</div>
        <div class="m-value">{{ m.nightDayCount }}<span class="m-unit">/</span>{{ m.turnaroundGapCount }}</div>
        <div class="m-sub">夜戏后次日不排早班</div>
      </div>
      <div class="metric-card" :class="rainOk ? 'accent-green' : 'accent-orange'">
        <div class="m-label">雨天替补覆盖</div>
        <div class="m-value">{{ m.rainCoveredDays }}<span class="m-unit">/{{ m.exteriorDayCount }} 外景日</span></div>
        <div class="m-sub">
          <template v-if="m.rainUncoveredDays">未覆盖 {{ m.rainUncoveredDays }} 日 · </template>
          平均配对距离 {{ m.rainAvgDistance }} 拍摄日
        </div>
      </div>
      <div class="metric-card accent-amber">
        <div class="m-label">演员档期计酬</div>
        <div class="m-value">{{ moneyWan(m.actorCostTotal) }}<span class="m-unit">元</span></div>
        <div class="m-sub">Σ 日酬 × 进组到杀青日历天数</div>
      </div>
      <div class="metric-card" :class="m.errorCount ? 'accent-red' : 'accent-green'">
        <div class="m-label">约束校验</div>
        <div class="m-value">{{ m.errorCount }}<span class="m-unit">硬违规</span></div>
        <div class="m-sub">{{ m.warningCount }} 条提示（拖拽后可能产生）</div>
      </div>
      <div class="metric-card">
        <div class="m-label">求解耗时</div>
        <div class="m-value">{{ (schedule.solveMillis / 1000).toFixed(1) }}<span class="m-unit">秒</span></div>
        <div class="m-sub">启发式元搜索 · 确定性种子</div>
      </div>
    </div>

    <div v-if="cmp" class="compare-strip">
      <span>📊 与传统按场景顺序的朴素排法对比：</span>
      <span>男主陆沉档期 <b>{{ cmp.starNaivePaidDays }}</b> 天 → <b>{{ cmp.starCurrentPaidDays }}</b> 天</span>
      <span class="compare-arrow">｜</span>
      <span>演员计酬成本 <b>{{ moneyWan(cmp.actorCostNaive) }}</b> → <b>{{ moneyWan(cmp.actorCostCurrent) }}</b> 元</span>
      <span class="compare-save">
        （男主档期压缩 {{ cmp.starNaivePaidDays - cmp.starCurrentPaidDays }} 天，约省
        {{ moneyWan((cmp.starNaivePaidDays - cmp.starCurrentPaidDays) * 120000) }} 片酬）
      </span>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { store } from '../store'
import { moneyWan } from '../labels'

const schedule = computed(() => store.schedule)
const project = computed(() => store.project || { actors: [], locations: [] })
const m = computed(() => schedule.value?.metrics || {})
const cmp = computed(() => schedule.value?.comparison || null)
const rainOk = computed(() => m.value.rainUncoveredDays === 0)
</script>
