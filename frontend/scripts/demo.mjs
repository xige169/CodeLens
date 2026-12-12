import { spawn } from 'node:child_process'
import { createServer } from 'node:net'
import { once } from 'node:events'
import { setTimeout as delay } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { preview } from 'vite'
import { startMysql } from './mysql.mjs'

const testing = process.argv.includes('--e2e')
const apiPort = testing ? '18182' : '8080'
const webPort = testing ? 5178 : Number(process.env.WEB_PORT || 5173)
const host = '127.0.0.1'
const backend = 'http://' + host + ':' + apiPort
// Never point the demo or the test browser at another running service.
for (const port of [Number(apiPort), webPort]) {
  const probe = createServer().listen(port, host)
  await once(probe, 'listening')
  probe.close()
}
const windows = process.platform === 'win32'
const wrapper = windows ? 'mvnw.cmd' : './mvnw'
// Browser tests use a fresh MySQL instance, even when a Maven test database is configured.
const database = testing
  ? { SPRING_PROFILES_ACTIVE: 'test', TEST_DB_URL: '' }
  : startMysql()
const goal = testing ? 'spring-boot:test-run' : 'spring-boot:run'
const api = spawn(wrapper, ['-B', '-ntp', goal], {
  cwd: fileURLToPath(new URL('../../backend/', import.meta.url)),
  shell: windows,
  stdio: 'inherit',
  env: {
    ...process.env,
    SERVER_PORT: apiPort, SERVER_ADDRESS: host,
    SERVER_SERVLET_SESSION_COOKIE_NAME: 'CODELENS_SESSION',
    ...database,
    TEACHER_USERNAME: 'teacher', SEED_DEMO: 'true',
    JUDGE_MODE: 'MOCK', LLM_MODE: 'MOCK',
  },
})

let server
api.once('exit', code => {
  server?.httpServer.close()
  process.exitCode = code ?? 1
})

async function start() {
  while (api.exitCode === null && !api.signalCode) {
    await delay(500)
    const ready = await fetch(backend + '/api/v1/auth/csrf', { signal: AbortSignal.timeout(1500) }).catch(() => null)
    if (!ready?.ok || api.exitCode !== null || api.signalCode) continue
    server = await preview({
      preview: { host, port: webPort, strictPort: true, proxy: { '/api': backend } },
    })
    console.log(testing ? '浏览器测试 · 独立 MySQL 测试库' : '本地演示 · MySQL 持久化 · 教师密码见 .local/teacher-password')
    server.printUrls()
    return
  }
}

start().catch(error => {
  api.kill()
  console.error(error)
  process.exitCode = 1
})
