import { spawn } from 'node:child_process'
import { createServer } from 'node:net'
import { once } from 'node:events'
import { setTimeout as delay } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { preview } from 'vite'

const testing = process.argv.includes('--e2e')
const apiPort = testing ? '18182' : '18180'
const webPort = testing ? 5178 : 5173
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
const api = spawn(wrapper, ['-B', '-ntp', 'spring-boot:run', '-Dspring-boot.run.useTestClasspath=true'], {
  cwd: fileURLToPath(new URL('../../backend/', import.meta.url)),
  shell: windows,
  stdio: 'inherit',
  env: {
    ...process.env,
    SERVER_PORT: apiPort, SERVER_ADDRESS: host,
    SPRING_DATASOURCE_URL: 'jdbc:h2:mem:codelens;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE',
    SPRING_DATASOURCE_USERNAME: 'sa', SPRING_DATASOURCE_PASSWORD: '',
    TEACHER_USERNAME: 'teacher', TEACHER_PASSWORD: 'teacher-test-pw', SEED_DEMO: 'true',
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
    console.log('本地演示 · H2 内存库 · 双 Mock · 退出后清空数据')
    server.printUrls()
    return
  }
}

start().catch(error => {
  api.kill()
  console.error(error)
  process.exitCode = 1
})
