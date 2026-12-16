// Same launch contract as the local demo. No credentials or redirect following.
import { waitForBackend } from '../../frontend/scripts/demo-ready.mjs'

const pid = Number(process.argv[2])
if (!Number.isSafeInteger(pid) || pid <= 0) throw new Error('Invalid Maven PID')
const isRunning = () => {
  try {
    process.kill(pid, 0)
    return true
  } catch {
    return false
  }
}
const ready = await waitForBackend('http://127.0.0.1:18184/api/v1/health/ready', {
  launchId: process.env.CODELENS_LAUNCH_ID, isRunning, timeoutMs: 180_000,
})
if (!ready) process.exitCode = 1
