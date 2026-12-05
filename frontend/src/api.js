// 后端 REST API 封装。生产环境前后端同源（Spring Boot 托管 dist），开发期由 Vite 代理。
async function request(path, options = {}) {
  const res = await fetch('/api' + path, {
    headers: { 'Content-Type': 'application/json' },
    ...options
  })
  if (!res.ok) {
    let message = `请求失败（HTTP ${res.status}）`
    try {
      const body = await res.json()
      if (body && body.error) message = body.error
    } catch {
      /* 非 JSON 错误体 */
    }
    throw new Error(message)
  }
  return res.json()
}

export const api = {
  health: () => request('/health'),
  project: () => request('/project'),
  schedule: () => request('/schedule'),
  optimize: (payload) =>
    request('/schedule/optimize', { method: 'POST', body: JSON.stringify(payload || {}) }),
  moveScene: (payload) =>
    request('/schedule/move', { method: 'POST', body: JSON.stringify(payload) }),
  rainSwap: (dayIndex) =>
    request('/schedule/rain-swap', { method: 'POST', body: JSON.stringify({ dayIndex }) }),
  reset: () => request('/schedule/reset', { method: 'POST' })
}
