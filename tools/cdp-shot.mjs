// 一次性 CDP 截图：打开场次详情弹窗并截图保存。
// 用法：node tools/cdp-shot.mjs <sceneId> <outPng>
const [sceneId = 's003', out = '/tmp/ccshots/modal.png'] = process.argv.slice(2);
const fs = await import('node:fs');

const list = await (await fetch('http://127.0.0.1:9333/json/list')).json();
let page = list.find(t => t.type === 'page' && t.webSocketDebuggerUrl);
if (!page) {
  await fetch('http://127.0.0.1:9333/json/new?http://localhost:18090/#board', { method: 'PUT' });
  await new Promise(r => setTimeout(r, 800));
  const l2 = await (await fetch('http://127.0.0.1:9333/json/list')).json();
  page = l2.find(t => t.type === 'page' && t.webSocketDebuggerUrl);
}
const ws = new WebSocket(page.webSocketDebuggerUrl);
await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });
let id = 0; const pending = new Map();
ws.onmessage = ev => { const m = JSON.parse(ev.data); if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); } };
const send = (method, params = {}) => new Promise(resolve => { const mid = ++id; pending.set(mid, resolve); ws.send(JSON.stringify({ id: mid, method, params })); });
await send('Page.enable');
await send('Runtime.enable');
await send('Emulation.setDeviceMetricsOverride', { width: 1680, height: 1000, deviceScaleFactor: 1, mobile: false });
await send('Page.navigate', { url: 'http://localhost:18090/#board' });
await new Promise(r => setTimeout(r, 4000));
await send('Runtime.evaluate', { expression: `__vm.selected = '${sceneId}'`, awaitPromise: true });
await new Promise(r => setTimeout(r, 800));
const shot = await send('Page.captureScreenshot', { format: 'png' });
fs.writeFileSync(out, Buffer.from(shot.result.data, 'base64'));
console.log('saved', out);
ws.close();
process.exit(0);
