import { performance } from 'node:perf_hooks'
import { setTimeout as delay } from 'node:timers/promises'

export async function waitForBackend(url, {
  isRunning,
  timeoutMs,
  request = fetch,
  sleep = delay,
  now = () => performance.now(),
}) {
  const deadline = now() + timeoutMs
  while (isRunning() && now() < deadline) {
    const remaining = Math.ceil(deadline - now())
    if (remaining <= 0) break
    const response = await request(url, {
      signal: AbortSignal.timeout(Math.min(1500, remaining)),
      redirect: 'manual',
    }).catch(() => null)
    if (response?.ok && isRunning() && now() < deadline) return true
    const wait = Math.ceil(deadline - now())
    if (wait > 0 && isRunning()) await sleep(Math.min(500, wait))
  }
  if (!isRunning()) return false
  throw new Error(`后端在 ${Math.ceil(timeoutMs / 1000)} 秒内未就绪。请查看上方 Maven、MySQL 或应用日志后重试。`)
}
