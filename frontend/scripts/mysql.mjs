import { execFileSync } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { parseEnv } from 'node:util'

const root = new URL('../../', import.meta.url)
const credentials = new URL('.local/mysql.env', root)
const teacher = new URL('.local/teacher-password', root)
const password = () => randomBytes(24).toString('base64url')

export function startMysql() {
  mkdirSync(new URL('.local/', root), { recursive: true, mode: 0o700 })
  if (!existsSync(credentials)) {
    const env = 'MYSQL_ROOT_PASSWORD=' + password() + '\nMYSQL_PASSWORD=' + password() + '\n'
    writeFileSync(credentials, env, { flag: 'wx', mode: 0o600 })
  }
  if (!existsSync(teacher)) writeFileSync(teacher, password() + '\n', { flag: 'wx', mode: 0o600 })
  const { MYSQL_PASSWORD } = parseEnv(readFileSync(credentials, 'utf8'))
  if (!MYSQL_PASSWORD) throw new Error('请检查 .local/mysql.env 中的 MYSQL_PASSWORD')

  execFileSync('docker', ['compose', 'up', '--detach', '--wait', 'mysql'], {
    cwd: fileURLToPath(root), stdio: 'inherit',
  })
  return {
    SPRING_DATASOURCE_URL: 'jdbc:mysql://127.0.0.1:3307/ai_judge?characterEncoding=utf8&connectionTimeZone=Asia/Shanghai',
    SPRING_DATASOURCE_USERNAME: 'ai_judge',
    SPRING_DATASOURCE_PASSWORD: MYSQL_PASSWORD,
    TEACHER_PASSWORD: readFileSync(teacher, 'utf8').trim(),
  }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) startMysql()
