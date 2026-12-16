import { performance } from 'node:perf_hooks'
import { setTimeout as delay } from 'node:timers/promises'

export async function waitForBackend(url, {
  launchId,
  isRunning,
  timeoutMs,
  request = fetch,
  sleep = delay,
  now = () => performance.now(),
}) {
  if (!launchId) throw new Error('缺少后端启动标识')
  const deadline = now() + timeoutMs
  while (isRunning() && now() < deadline) {
    const remaining = Math.ceil(deadline - now())
    if (remaining <= 0) break
    const response = await request(url, {
      signal: AbortSignal.timeout(Math.min(1500, remaining)),
      redirect: 'manual',
    }).catch(() => null)
    if (response) {
      if (response.headers.get('X-CodeLens-Launch-Id') !== launchId) {
        await response.body?.cancel()
        throw new Error('就绪探测响应不属于本次启动的后端，请检查端口占用。')
      }
      if (response.status === 200) {
        const body = await response.json().catch(() => null)
        if (body?.status === 'UP' && Object.keys(body).length === 1 && isRunning() && now() < deadline) return true
      } else {
        await response.body?.cancel()
      }
    }
    const wait = Math.ceil(deadline - now())
    if (wait > 0 && isRunning()) await sleep(Math.min(500, wait))
  }
  if (!isRunning()) return false
  throw new Error(`后端在 ${Math.ceil(timeoutMs / 1000)} 秒内未就绪。请查看上方 Maven、MySQL 或应用日志后重试。`)
}
