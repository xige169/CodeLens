import { execFile } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { promisify } from 'node:util'
import { expect, test } from '@playwright/test'

const python = promisify(execFile)
const root = fileURLToPath(new URL('../../', import.meta.url))

test('Python 接入与模型验收命令通过独立 Mock 后端', async ({ baseURL }) => {
  test.skip(process.env.CODELENS_TEST_CLI !== 'true', '由 CI 在隔离环境中运行 Python 验收')
  test.setTimeout(60_000)
  const { stderr } = await python('python3', ['-m', 'unittest', 'discover', '-s', 'integration', '-v'], {
    cwd: root,
    env: { ...process.env, CODELENS_TEST_PORT: new URL(baseURL!).port },
    timeout: 50_000,
  })
  expect(stderr).toMatch(/test_model_probe_on_seeded_mock_stack[\s\S]*\bok\b/)
})
