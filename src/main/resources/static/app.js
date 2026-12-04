/* 拍摄通告单系统 · Vue 3 前端（全局构建，免打包） */
const { createApp } = Vue;

const PROFILES = {
  balanced: { wTransition: 1.0, wActor: 1.0, wDay: 1.0, wNight: 1.0, iterations: 35000 },
  location: { wTransition: 4.0, wActor: 0.4, wDay: 1.0, wNight: 1.0, iterations: 12000 },
  star:     { wTransition: 0.35, wActor: 3.0, wDay: 1.0, wNight: 1.0, iterations: 55000 }
};

const app = createApp({
  data() {
    const initialTab = ['board', 'calls', 'scenes', 'analysis'].includes(location.hash.slice(1))
      ? location.hash.slice(1) : 'board';
    return {
      state: null,
      busy: false,
      tab: initialTab,
      tabs: [
        { key: 'board', label: '🎬 排期看板' },
        { key: 'calls', label: '📋 通告单' },
        { key: 'scenes', label: '🎞 场次库' },
        { key: 'analysis', label: '📊 取舍分析' }
      ],
      presets: [
        { key: 'balanced', name: '均衡取舍', desc: '演员档期费 / 转场费 / 日成本同权，块排序 + 适度精修' },
        { key: 'location', name: '场景集中', desc: '高转场权重：同场景尽量连拍，转场最少、块结构最干净' },
        { key: 'star', name: '明星档期', desc: '高演员权重：把高片酬主演进组到杀青压到最紧' }
      ],
      activePreset: 'balanced',
      showWeights: false,
      weights: { wTransition: 1.0, wActor: 1.0, wDay: 1.0, wNight: 1.0 },
      weightDefs: [
        { key: 'wTransition', label: '转场/连拍权重', hint: '越大越倾向同场景连拍、减少跨地移动' },
        { key: 'wActor', label: '演员档期权重', hint: '越大越优先压缩高片酬演员的进组—杀青跨度' },
        { key: 'wDay', label: '拍摄日成本权重', hint: '控制总拍摄天数（剧组基础开支）' },
        { key: 'wNight', label: '夜戏附加权重', hint: '夜戏日的灯光/夜补/作息扰动成本' }
      ],
      filters: { q: '', location: '', inOut: '', light: '', actor: '' },
      tradeoff: [],
      tradeoffLoading: false,
      selected: null,          // 选中的场次 id
      dragSceneId: null,
      dragFromDay: null,
      dropHint: null,          // { day: index|'new', pos }
      toasts: [],
      toastSeq: 0
    };
  },

  computed: {
    sceneMap() {
      const m = {};
      (this.state?.scenes || []).forEach(s => { m[s.id] = s; });
      return m;
    },
    actorMap() {
      const m = {};
      (this.state?.actors || []).forEach(a => { m[a.id] = a; });
      return m;
    },
    locMap() {
      const m = {};
      (this.state?.locations || []).forEach(l => { m[l.id] = l; });
      return m;
    },
    selectedScene() {
      return this.selected ? this.sceneMap[this.selected] : null;
    },
    filteredScenes() {
      if (!this.state) return [];
      const f = this.filters;
      const q = f.q.trim().toLowerCase();
      return this.state.scenes.filter(s => {
        if (f.location && s.locationId !== f.location) return false;
        if (f.inOut === '内' && s.exterior) return false;
        if (f.inOut === '外' && !s.exterior) return false;
        if (f.light === '日' && s.night) return false;
        if (f.light === '夜' && !s.night) return false;
        if (f.actor && !s.actorIds.includes(f.actor)) return false;
        if (q) {
          const hay = `${s.no} ${s.title} ${this.locName(s.locationId)} ${this.castNames(s.id).join(' ')}`.toLowerCase();
          if (!hay.includes(q)) return false;
        }
        return true;
      });
    }
  },

  mounted() {
    this.loadState();
    window.addEventListener('hashchange', () => {
      const k = location.hash.slice(1);
      if (this.tabs.some(t => t.key === k)) this.tab = k;
    });
    if (this.tab === 'analysis') this.loadTradeoff();
  },

  methods: {
    switchTab(key) {
      this.tab = key;
      try { history.replaceState(null, '', '#' + key); } catch (e) { /* ignore */ }
      if (key === 'analysis' && !this.tradeoff.length && !this.tradeoffLoading) this.loadTradeoff();
    },

    // ---------- 基础设施 ----------
    async api(path, options = {}) {
      const res = await fetch(path, {
        headers: { 'Content-Type': 'application/json' },
        ...options
      });
      let data = null;
      try { data = await res.json(); } catch (e) { /* 非 JSON */ }
      if (!res.ok) {
        const err = new Error((data && data.error) || `请求失败 HTTP ${res.status}`);
        err.violations = (data && data.violations) || [];
        throw err;
      }
      return data;
    },

    toast(text, type = 'success', violations = []) {
      const id = ++this.toastSeq;
      this.toasts.push({ id, text, type, violations });
      setTimeout(() => {
        this.toasts = this.toasts.filter(t => t.id !== id);
      }, violations.length ? 10000 : 6500);
    },

    async loadState() {
      try {
        this.state = await this.api('/api/state');
        this.syncWeights();
      } catch (e) {
        this.toast('无法连接后端服务：' + e.message, 'error');
      }
    },

    syncWeights() {
      if (!this.state?.config) return;
      const c = this.state.config;
      this.weights.wTransition = c.wTransition;
      this.weights.wActor = c.wActor;
      this.weights.wDay = c.wDay;
      this.weights.wNight = c.wNight;
    },

    wan(n) {
      if (n == null) return '—';
      const w = n / 10000;
      return (w >= 100 ? Math.round(w) : w.toFixed(1)) + ' 万';
    },
    yuan(n) {
      if (n == null) return '—';
      return Math.round(n).toLocaleString('zh-CN');
    },
    issueIcon(level) {
      return { OK: '✅', WARN: '⚠️', ERROR: '⛔', INFO: 'ℹ️' }[level] || '•';
    },

    scene(sid) { return this.sceneMap[sid] || { no: '?', title: '?', actorIds: [], hours: 0 }; },
    inOutLabel(s) { return s && s.exterior ? '外' : '内'; },
    lightLabel(s) { return s && s.night ? '夜戏' : '日戏'; },
    locName(id) { return this.locMap[id] ? this.locMap[id].name : id; },
    actor(id) { return this.actorMap[id] || { name: id, role: '', dailyRate: 0, child: false }; },
    isChild(id) { return !!this.actorMap[id]?.child; },
    castNames(sid) {
      const s = this.sceneMap[sid];
      if (!s) return [];
      return s.actorIds.map(aid => this.actorMap[aid] ? this.actorMap[aid].name : aid);
    },
    dayOfScene(sid) {
      if (!this.state) return -1;
      return this.state.days.findIndex(d => d.sceneIds.includes(sid));
    },
    dayDate(idx) {
      return this.state?.days[idx] ? this.state.days[idx].date : '';
    },
    loadPct(d) {
      const cap = this.state?.config?.dayCapacityHours || 10;
      return Math.min(100, Math.round((d.totalHours / cap) * 100));
    },
    loadColor(d) {
      const p = d.totalHours / (this.state?.config?.dayCapacityHours || 10);
      if (p >= 0.98) return 'linear-gradient(90deg,#e86a6a,#d64545)';
      if (p >= 0.85) return 'linear-gradient(90deg,#f0c36d,#dd9322)';
      return 'linear-gradient(90deg,#5b9bfa,#2f5bea)';
    },

    // ---------- 排期操作 ----------
    async runPreset(key) {
      const p = PROFILES[key];
      if (!p || this.busy) return;
      this.activePreset = key;
      this.weights = { wTransition: p.wTransition, wActor: p.wActor, wDay: p.wDay, wNight: p.wNight };
      this.busy = true;
      try {
        const data = await this.api('/api/optimize', {
          method: 'POST',
          body: JSON.stringify({
            wTransition: p.wTransition, wActor: p.wActor, wDay: p.wDay, wNight: p.wNight,
            iterations: p.iterations, mode: 'global'
          })
        });
        this.state = data;
        this.toast(data.message || '排期完成', 'success');
      } catch (e) {
        this.toast('自动排期失败：' + e.message, 'error', e.violations);
      } finally {
        this.busy = false;
      }
    },

    async autoSchedule() {
      if (this.busy) return;
      this.busy = true;
      try {
        // 不传 mode：有锁定场次时后端自动走“尊重锁定”的局部优化，否则全局重排
        const data = await this.api('/api/optimize', {
          method: 'POST',
          body: JSON.stringify({
            wTransition: this.weights.wTransition, wActor: this.weights.wActor,
            wDay: this.weights.wDay, wNight: this.weights.wNight
          })
        });
        this.state = data;
        this.activePreset = this.presetKeyFromWeights();
        this.toast(data.message || '排期完成', 'success');
      } catch (e) {
        this.toast('排期失败：' + e.message, 'error', e.violations);
      } finally {
        this.busy = false;
      }
    },

    presetKeyFromWeights() {
      const w = this.weights;
      if (w.wActor >= 2.0 && w.wTransition <= 0.9) return 'star';
      if (w.wTransition >= 2.0 && w.wActor <= 0.9) return 'location';
      return 'balanced';
    },

    async applyWeights() {
      if (this.busy) return;
      this.busy = true;
      try {
        const data = await this.api('/api/optimize', {
          method: 'POST',
          body: JSON.stringify({
            wTransition: this.weights.wTransition, wActor: this.weights.wActor,
            wDay: this.weights.wDay, wNight: this.weights.wNight
          })
        });
        this.state = data;
        this.activePreset = this.presetKeyFromWeights();
        this.toast(data.message || '已按权重重新排期', 'success');
      } catch (e) {
        this.toast('重新排期失败：' + e.message, 'error', e.violations);
      } finally {
        this.busy = false;
      }
    },

    async resetAll() {
      if (this.busy) return;
      this.busy = true;
      try {
        this.state = await this.api('/api/reset', { method: 'POST' });
        this.activePreset = 'balanced';
        this.syncWeights();
        this.toast('已重置为种子剧本与均衡策略排期');
      } catch (e) {
        this.toast('重置失败：' + e.message, 'error');
      } finally {
        this.busy = false;
      }
    },

    async toggleLock(sid) {
      const locked = !this.state.locked[sid];
      try {
        this.state = await this.api('/api/lock', {
          method: 'POST',
          body: JSON.stringify({ sceneId: sid, locked })
        });
        this.toast(locked ? '已锁定该场次，自动优化时保持在当前拍摄日' : '已解除锁定');
      } catch (e) {
        this.toast('锁定操作失败：' + e.message, 'error');
      }
    },

    openScene(sid) { this.selected = sid; },

    async moveSelectedTo(value) {
      const dayIndex = Number(value);
      const sid = this.selected;
      if (sid == null) return;
      await this.doAssign(sid, dayIndex, null, true);
    },

    // ---------- 拖拽 ----------
    onDragStart(e, sid, dayIndex) {
      this.dragSceneId = sid;
      this.dragFromDay = dayIndex;
      e.dataTransfer.effectAllowed = 'move';
      try { e.dataTransfer.setData('text/plain', sid); } catch (_) {}
    },

    onDragEnd() {
      this.dragSceneId = null;
      this.dragFromDay = null;
      this.dropHint = null;
    },

    computePos(colEl, clientY) {
      const cards = Array.from(colEl.querySelectorAll('.scene-card'));
      for (let i = 0; i < cards.length; i++) {
        const r = cards[i].getBoundingClientRect();
        if (clientY < r.top + r.height / 2) return i;
      }
      return cards.length;
    },

    onDragOver(e, d) {
      e.preventDefault();
      e.dataTransfer.dropEffect = 'move';
      const pos = this.computePos(e.currentTarget, e.clientY);
      this.dropHint = { day: d.index, pos };
    },

    onDragLeave(e, d) {
      if (e.currentTarget.contains(e.relatedTarget)) return;
      if (this.dropHint && this.dropHint.day === d.index) this.dropHint = null;
    },

    async onDrop(e, d) {
      e.preventDefault();
      const sid = this.dragSceneId || (e.dataTransfer.getData('text/plain') || '');
      const rawPos = this.computePos(e.currentTarget, e.clientY);
      this.dropHint = null;
      this.dragSceneId = null;
      if (!sid) return;
      // 同日重排时，服务端会先移除场次，插入位置需补偿移除造成的下标前移
      let position = rawPos;
      if (this.dragFromDay === d.index) {
        const curIdx = d.sceneIds.indexOf(sid);
        if (curIdx >= 0 && rawPos > curIdx) position = rawPos - 1;
      }
      await this.doAssign(sid, d.index, position, false);
    },

    onDragOverNew(e) {
      e.preventDefault();
      e.dataTransfer.dropEffect = 'move';
      this.dropHint = { day: 'new', pos: 0 };
    },

    async onDropNew(e) {
      e.preventDefault();
      const sid = this.dragSceneId || (e.dataTransfer.getData('text/plain') || '');
      this.dropHint = null;
      this.dragSceneId = null;
      if (!sid || !this.state) return;
      await this.doAssign(sid, this.state.days.length, null, false);
    },

    async doAssign(sid, dayIndex, position, fromModal) {
      try {
        const body = { sceneId: sid, dayIndex };
        if (position != null) body.position = position;
        const data = await this.api('/api/assign', { method: 'POST', body: JSON.stringify(body) });
        this.state = data;
        this.toast(data.message || '已移动场次');
        if (fromModal) { /* 弹窗保持打开，内容随状态刷新 */ }
      } catch (e) {
        this.toast(e.message, 'error', e.violations);
      }
    },

    // ---------- 雨天演练 ----------
    async weatherSwap(dayIndex) {
      if (this.busy) return;
      this.busy = true;
      try {
        this.state = await this.api('/api/weather/swap', {
          method: 'POST', body: JSON.stringify({ dayIndex })
        });
        this.toast('雨天演练完成：外景已与内景替补对调，可在横幅处撤销', 'warn');
      } catch (e) {
        this.toast('雨天替换失败：' + e.message, 'error', e.violations);
      } finally {
        this.busy = false;
      }
    },

    async weatherUndo() {
      try {
        this.state = await this.api('/api/weather/undo', { method: 'POST' });
        this.toast('已撤销雨天替换，恢复原排期');
      } catch (e) {
        this.toast('撤销失败：' + e.message, 'error');
      }
    },

    // ---------- 策略对比 ----------
    async loadTradeoff() {
      if (this.tradeoffLoading) return;
      this.tradeoffLoading = true;
      try {
        this.tradeoff = await this.api('/api/tradeoff');
      } catch (e) {
        this.toast('策略对比计算失败：' + e.message, 'error');
      } finally {
        this.tradeoffLoading = false;
      }
    },

    printCallsheet() {
      this.switchTab('calls');
      this.$nextTick(() => setTimeout(() => window.print(), 150));
    }
  }
});

// 便于自动化冒烟验证（内部工具）
window.__vm = app.mount('#app');
