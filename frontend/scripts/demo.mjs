import { execFileSync, spawn, spawnSync } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { createServer } from 'node:net'
import { once } from 'node:events'
import { setTimeout as delay } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { preview } from 'vite'
import { startMysql } from './mysql.mjs'

const testing = process.argv.includes('--e2e')
const isolated = !testing && process.argv.includes('--isolated')
const temporary = testing || isolated
const apiPort = testing ? '18182' : isolated ? '18183' : '8080'
const webPort = testing ? 5178 : Number(process.env.WEB_PORT || (isolated ? 5179 : 5173))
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
// TestMysql owns the temporary container. Never reuse a configured external test database.
const database = temporary
  ? { SPRING_PROFILES_ACTIVE: 'test', TEST_DB_URL: '' }
  : startMysql()
if (isolated) database.APP_TEACHER_PASSWORD = randomBytes(12).toString('base64url')
const judgeMode = temporary ? 'MOCK' : (process.env.JUDGE_MODE || 'DOCKER')
if (judgeMode === 'DOCKER') {
  const image = process.env.APP_IMAGE || process.env.JUDGE_IMAGE || 'ai-judge-cpp:1'
  const check = spawnSync('docker', ['image', 'inspect', image], { stdio: 'ignore' })
  if (check.status !== 0) {
    if (image !== 'ai-judge-cpp:1') throw new Error('找不到自定义判题镜像，请检查 JUDGE_IMAGE')
    console.log('首次启动，正在构建 C++17 判题镜像…')
    execFileSync('docker', ['build', '-t', image, fileURLToPath(new URL('../../docker/', import.meta.url))], { stdio: 'inherit' })
  }
}
const goal = temporary ? 'spring-boot:test-run' : 'spring-boot:run'
const api = spawn(wrapper, ['-B', '-ntp', goal], {
  cwd: fileURLToPath(new URL('../../backend/', import.meta.url)),
  shell: windows,
  stdio: 'inherit',
  env: {
    ...process.env,
    SERVER_PORT: apiPort, SERVER_ADDRESS: host,
    SERVER_SERVLET_SESSION_COOKIE_NAME: temporary ? 'CODELENS_SESSION_' + apiPort : 'CODELENS_SESSION',
    ...database,
    APP_TEACHER: 'teacher', APP_SEED: 'true',
    APP_JUDGE_MODE: judgeMode,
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
    if (isolated) {
      console.log('独立演示 · 临时数据库 · 退出后清除本轮数据 · 后端 ' + backend)
      console.log('教师 teacher · 本次密码 ' + database.APP_TEACHER_PASSWORD)
    } else {
      console.log(testing ? '浏览器测试 · 独立 MySQL 测试库' : '本地演示 · 判题 ' + judgeMode + ' · MySQL 持久化 · 教师密码见 .local/teacher-password')
    }
    server.printUrls()
    return
  }
}

start().catch(error => {
  api.kill()
  console.error(error)
  process.exitCode = 1
})
