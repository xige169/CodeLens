import { randomBytes } from 'node:crypto'
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

export function createDemoCredentials() {
  const directory = mkdtempSync(join(tmpdir(), 'codelens-demo-'))
  const file = join(directory, 'teacher-password')
  const password = randomBytes(24).toString('base64url')
  const cleanup = () => rmSync(directory, { recursive: true, force: true })
  try {
    writeFileSync(file, password + '\n', { flag: 'wx', mode: 0o600 })
  } catch (error) {
    cleanup()
    throw error
  }
  return { file, password, cleanup }
}
