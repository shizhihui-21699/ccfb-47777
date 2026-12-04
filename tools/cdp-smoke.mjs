// 轻量 CDP 冒烟测试：驱动无头 Chrome 验证页面渲染、布局、VM 操作与模拟拖拽。
// 用法：先启动带 --remote-debugging-port=9333 的 Chrome，再 node tools/cdp-smoke.mjs
const CDP_PORT = 9333;
const BASE = 'http://localhost:18090';

const sleep = ms => new Promise(r => setTimeout(r, ms));

async function cdpConnect() {
  const list = await (await fetch(`http://127.0.0.1:${CDP_PORT}/json/list`)).json();
  let page = list.find(t => t.type === 'page' && t.webSocketDebuggerUrl);
  if (!page) {
    await fetch(`http://127.0.0.1:${CDP_PORT}/json/new?${BASE}/#board`, { method: 'PUT' });
    await sleep(500);
    const list2 = await (await fetch(`http://127.0.0.1:${CDP_PORT}/json/list`)).json();
    page = list2.find(t => t.type === 'page' && t.webSocketDebuggerUrl);
  }
  const ws = new WebSocket(page.webSocketDebuggerUrl);
  await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });
  let id = 0;
  const pending = new Map();
  ws.onmessage = ev => {
    const msg = JSON.parse(ev.data);
    if (msg.id && pending.has(msg.id)) { pending.get(msg.id)(msg); pending.delete(msg.id); }
  };
  const send = (method, params = {}) => new Promise(resolve => {
    const mid = ++id;
    pending.set(mid, resolve);
    ws.send(JSON.stringify({ id: mid, method, params }));
  });
  await send('Runtime.enable');
  await send('Page.enable');
  return { send, ws };
}

async function evalJs(send, expression, awaitPromise = true) {
  const r = await send('Runtime.evaluate', {
    expression, awaitPromise, returnByValue: true, timeout: 30000
  });
  if (r.result?.exceptionDetails) {
    throw new Error('JS异常: ' + JSON.stringify(r.result.exceptionDetails.exception?.description || r.result.exceptionDetails.text));
  }
  return r.result?.result?.value;
}

const results = [];
function check(name, ok, detail = '') {
  results.push({ name, ok, detail });
  console.log(`${ok ? '✅' : '❌'} ${name}${detail ? ' — ' + detail : ''}`);
}

const { send, ws } = await cdpConnect();

// 1) 打开看板并等待 state 渲染
await send('Page.navigate', { url: `${BASE}/#board` });
await sleep(3500);
const board = await evalJs(send, `(() => ({
  hasVm: !!window.__vm,
  cards: document.querySelectorAll('.scene-card').length,
  cols: document.querySelectorAll('.day-col').length,
  newCol: document.querySelectorAll('.new-day-col').length,
  kpi: document.querySelectorAll('.kpi').length,
  docOverflowX: document.documentElement.scrollWidth > window.innerWidth + 2,
  docScrollWidth: document.documentElement.scrollWidth,
  innerWidth: window.innerWidth
}))()`);
check('Vue 实例与看板渲染', board.hasVm && board.cards === 360 && board.cols === 51 && board.newCol === 1,
  `cards=${board.cards} dayCols=${board.cols} newCol=${board.newCol} kpi=${board.kpi}`);
check('看板页无整页横向溢出', !board.docOverflowX, `scrollWidth=${board.docScrollWidth} inner=${board.innerWidth}`);

// 2) 冲突移动应被后端拒绝（s001 -> 满负荷 D1）
const conflict = await evalJs(send, `(async () => {
  const before = __vm.dayOfScene('s001');
  await __vm.doAssign('s001', 0, null);
  await new Promise(r => setTimeout(r, 600));
  return { before, after: __vm.dayOfScene('s001'), toast: __vm.toasts.map(t => t.text).slice(-1)[0],
    violations: __vm.toasts.map(t => t.violations).flat().slice(-1) };
})()`);
check('超载拖拽被拒绝且场次不动', conflict.after === conflict.before && /拒绝/.test(conflict.toast || ''),
  `before=D${conflict.before + 1} after=D${conflict.after + 1} toast=${conflict.toast}`);

// 3) 模拟真实 HTML5 拖拽事件链：把 s010 拖到 D2(idx1) 列
const drag = await evalJs(send, `(async () => {
  const sid = 's010';
  const before = __vm.dayOfScene(sid);
  const card = document.querySelector('.scene-card[data-scene-id="s010"]');
  const targetCol = document.querySelectorAll('.day-col')[1];
  const dt = new DataTransfer();
  card.dispatchEvent(new DragEvent('dragstart', { bubbles: true, cancelable: true, dataTransfer: dt }));
  const rect = targetCol.getBoundingClientRect();
  targetCol.dispatchEvent(new DragEvent('dragover', { bubbles: true, cancelable: true, dataTransfer: dt, clientY: rect.top + 120 }));
  targetCol.dispatchEvent(new DragEvent('drop', { bubbles: true, cancelable: true, dataTransfer: dt, clientY: rect.top + 120 }));
  card.dispatchEvent(new DragEvent('dragend', { bubbles: true, cancelable: true, dataTransfer: dt }));
  await new Promise(r => setTimeout(r, 1200));
  return { before: before + 1, after: __vm.dayOfScene(sid) + 1, hintCleared: __vm.dropHint === null };
})()`);
check('模拟拖拽事件链完成改期', drag.after === 2 && drag.hintCleared, `D${drag.before} -> D${drag.after}`);

// 4) 锁定
const lock = await evalJs(send, `(async () => {
  await __vm.toggleLock('s002');
  await new Promise(r => setTimeout(r, 400));
  return __vm.state.locked['s002'] === true;
})()`);
check('锁定场次接口与状态', lock);

// 5) 通告单页渲染
await evalJs(send, `__vm.switchTab('calls')`);
await sleep(800);
const calls = await evalJs(send, `(() => ({ sheets: document.querySelectorAll('.call-sheet').length,
  rows: document.querySelectorAll('.cs-table tbody tr').length,
  lateTags: document.querySelectorAll('.late-tag').length }))()`);
check('通告单全部日卡与场次行', calls.sheets === 51 && calls.rows === 360, `sheets=${calls.sheets} rows=${calls.rows} lateTags=${calls.lateTags}`);

// 6) 分析页布局测量（等 tradeoff）
await evalJs(send, `__vm.switchTab('analysis')`);
await evalJs(send, `(async () => { for (let i=0;i<40 && !__vm.tradeoff.length;i++) await new Promise(r=>setTimeout(r,500)); return __vm.tradeoff.length; })()`);
await sleep(500);
const layout = await evalJs(send, `(() => {
  const ts = document.querySelector('.cost-scroll');
  const panels = [...document.querySelectorAll('.analysis-grid .panel')];
  const right = panels[1];
  return {
    tradeCards: document.querySelectorAll('.trade-card').length,
    rainCards: document.querySelectorAll('.rain-card').length,
    docOverflowX: document.documentElement.scrollWidth > window.innerWidth + 2,
    docScrollWidth: document.documentElement.scrollWidth,
    costScroll: ts ? { cw: ts.clientWidth, sw: ts.scrollWidth, ox: getComputedStyle(ts).overflowX } : null,
    rightPanel: right ? { cw: right.clientWidth, sw: right.scrollWidth } : null
  };
})()`);
check('取舍对比三卡 + 雨天预案渲染', layout.tradeCards === 3 && layout.rainCards >= 20, `trade=${layout.tradeCards} rain=${layout.rainCards}`);
check('分析页无整页横向溢出', !layout.docOverflowX, `docSW=${layout.docScrollWidth} inner=1680 costScroll=${JSON.stringify(layout.costScroll)}`);

ws.close();
const failed = results.filter(r => !r.ok);
console.log(`\\n${results.length - failed.length}/${results.length} 通过`);
process.exit(failed.length ? 1 : 0);
