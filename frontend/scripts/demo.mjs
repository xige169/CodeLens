import { execFileSync, spawn, spawnSync } from 'node:child_process'
import { randomUUID } from 'node:crypto'
import { createServer } from 'node:net'
import { once } from 'node:events'
import { fileURLToPath } from 'node:url'
import { preview } from 'vite'
import { createDemoCredentials } from './demo-credentials.mjs'
import { startMysql } from './mysql.mjs'
import { waitForBackend } from './demo-ready.mjs'

const testing = process.argv.includes('--e2e')
const isolated = !testing && process.argv.includes('--isolated')
const temporary = testing || isolated
const apiPort = testing ? '18182' : isolated ? '18183' : '8080'
const webPort = testing ? 5178 : Number(process.env.WEB_PORT || (isolated ? 5179 : 5173))
const startupTimeoutMs = Number(process.env.CODELENS_STARTUP_TIMEOUT_MS || (testing ? 150_000 : 240_000))
if (!Number.isInteger(webPort) || webPort < 1 || webPort > 65535 || webPort === Number(apiPort)) {
  throw new Error('WEB_PORT 应为 1～65535 之间且不同于后端端口 ' + apiPort + ' 的整数')
}
if (!Number.isSafeInteger(startupTimeoutMs) || startupTimeoutMs < 1000 || startupTimeoutMs > 900_000) {
  throw new Error('CODELENS_STARTUP_TIMEOUT_MS 应为 1000～900000 之间的整数')
}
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
const credentials = isolated ? createDemoCredentials() : null
if (credentials) {
  database.APP_TEACHER_PASSWORD = credentials.password
  process.once('exit', credentials.cleanup)
  for (const [signal, code] of [['SIGINT', 130], ['SIGTERM', 143]]) {
    process.once(signal, () => {
      credentials.cleanup()
      process.exitCode = code
      api.kill()
    })
  }
}
const launchId = randomUUID()
const api = spawn(wrapper, ['-B', '-ntp', goal], {
  cwd: fileURLToPath(new URL('../../backend/', import.meta.url)),
  shell: windows,
  stdio: 'inherit',
  env: {
    ...process.env,
    CODELENS_LAUNCH_ID: launchId,
    SERVER_PORT: apiPort, SERVER_ADDRESS: host,
    SERVER_SERVLET_SESSION_COOKIE_NAME: temporary ? 'CODELENS_SESSION_' + apiPort : 'CODELENS_SESSION',
    ...database,
    APP_TEACHER: 'teacher', APP_SEED: 'true',
    APP_JUDGE_MODE: judgeMode,
  },
})

let server
let launchFailed = false
api.once('error', error => {
  launchFailed = true
  process.exitCode = 1
  console.error('无法启动 Maven 后端：' + error.message)
})
api.once('exit', code => {
  server?.httpServer.close()
  if (!process.exitCode) process.exitCode = code ?? 1
})
const isRunning = () => !launchFailed && api.exitCode === null && !api.signalCode

async function start() {
  if (!await waitForBackend(backend + '/api/v1/health/ready', { launchId, isRunning, timeoutMs: startupTimeoutMs })) {
    if (!process.exitCode) process.exitCode = 1
    return
  }
  server = await preview({
    preview: { host, port: webPort, strictPort: true, proxy: { '/api': backend } },
  })
  if (!isRunning()) {
    server.httpServer.close()
    if (!process.exitCode) process.exitCode = 1
    return
  }
  if (isolated) {
    console.log('独立演示 · 临时数据库 · 退出后清除本轮数据 · 后端 ' + backend)
    console.log('教师 teacher · 密码文件 ' + credentials.file)
  } else {
    console.log(testing ? '浏览器测试 · 独立 MySQL 测试库' : '本地演示 · 判题 ' + judgeMode + ' · MySQL 持久化 · 教师密码见 .local/teacher-password')
  }
  server.printUrls()
}

start().catch(error => {
  api.kill()
  console.error(error)
  process.exitCode = 1
})
