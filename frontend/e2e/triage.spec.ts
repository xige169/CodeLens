import { expect, test, type APIRequestContext } from '@playwright/test'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const fixtures = JSON.parse(readFileSync(fileURLToPath(new URL('../../backend/src/main/resources/mock/fixtures.json', import.meta.url)), 'utf8'))
const accepted = fixtures.find((row: { code: string }) => row.code === 'SUM').examples.find((item: { kind: string }) => item.kind === 'AC').source
const endpoint = '/api/v1/submissions/triage'
const password = 'teacher-test-pw'

async function post(api: APIRequestContext, path: string, data?: unknown) {
  const { token } = await (await api.get('/api/v1/auth/csrf')).json()
  const response = await api.post('/api/v1' + path, { data, headers: { 'X-CSRF-TOKEN': token } })
  expect(response.ok(), path + ': ' + response.status()).toBeTruthy()
  return response
}

test('教师跨页跟进末次提交，已纠正的错误不回流，学生无权访问', async ({ page, browser, baseURL }) => {
  test.setTimeout(90_000)
  expect((await page.request.get(endpoint)).status()).toBe(401)
  const student = await browser.newContext({ baseURL })
  const api = student.request
  async function submit(username: string, kinds: string[]) {
    const account = { username, password }
    await post(api, '/auth/register', account)
    await post(api, '/auth/login', account)
    expect((await api.get(endpoint)).status()).toBe(403)
    const { items } = await (await api.get('/api/v1/problems?title=整数求和')).json()
    const { id: problemId, revision } = items[0]
    const { examples } = await (await api.get('/api/v1/problems/' + problemId + '/submission-options')).json()
    for (const kind of kinds) {
      const source = kind === 'UNMATCHED' ? 'int main(){return 3;}' : kind === 'AC' ? accepted
        : examples.find((e: { kind: string }) => e.kind === kind).sourceCode
      const { evaluationId } = await (await post(api, '/submissions', { problemId, revision, sourceCode: source, language: 'CPP17' })).json()
      await expect.poll(async () => {
        const row = await (await api.get('/api/v1/evaluations/' + evaluationId + '/status')).json()
        return row.status
      }, { timeout: 15_000 }).toBe(kind === 'UNMATCHED' ? 'FAILED' : 'COMPLETED')
    }
    await post(api, '/auth/logout')
  }
  try {
    await submit('lab-01', ['BOUNDARY', 'AC'])
    await submit('lab-02', ['CE'])
    await submit('lab-03', ['UNMATCHED'])
    await submit('lab-04', ['BOUNDARY'])
  } finally {
    await student.close()
  }
  await post(page.request, '/auth/login', { username: 'teacher', password })
  const range = endpoint + '?studentName=lab-&problemTitle=求和'
  const result = await (await page.request.get(range + '&pageSize=1&page=2')).json()
  expect(result).toMatchObject({ total: 4, counts: { HELP: 2, REVIEW: 1, ACTIVE: 0, PASSED: 1 } })
  expect(result.items).toHaveLength(1)
  expect(result.items[0]).not.toHaveProperty('sourceCode')
  // Before the corrected submission, the old wrong answer *was* the last one in the window.
  const passed = await (await page.request.get(range + '&bucket=PASSED')).json()
  expect(passed.total).toBe(1)
  const cutoff = encodeURIComponent(passed.items[0].createdAt)
  const earlier = await (await page.request.get(range + '&bucket=HELP&endTime=' + cutoff)).json()
  expect(earlier.items.map((row: { studentName: string }) => row.studentName)).toEqual(['lab-01'])
  const wrong = await (await page.request.get(range + '&verdict=WA')).json()
  expect(wrong.items.map((row: { studentName: string }) => row.studentName)).toEqual(['lab-04'])
  expect((await page.request.get(range + '&bucket=BAD')).status()).toBe(400)
  expect((await page.request.get(range + '&startTime=2026-01-03T00:00&endTime=2026-01-01T00:00')).status()).toBe(400)
  await page.goto('/#/submissions?studentName=lab-')
  await page.getByRole('link', { name: '教学跟进' }).click()
  await expect(page.locator('tbody tr')).toHaveCount(4)
  await page.getByRole('button', { name: /需要辅导.*2/ }).click()
  await expect(page.locator('tbody tr')).toHaveCount(2)
  await expect(page.locator('tbody')).toContainText('编译错误')
  await expect(page.locator('tbody')).not.toContainText('lab-01')
  await page.reload()
  await expect(page.getByRole('button', { name: /需要辅导/ })).toHaveAttribute('aria-pressed', 'true')
  await page.setViewportSize({ width: 360, height: 768 })
  await expect(page.getByRole('button', { name: /评测异常/ })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360)
  await page.getByRole('button', { name: /评测异常/ }).click()
  await expect(page.locator('tbody tr')).toHaveCount(1)
  await expect(page.locator('tbody')).toContainText('lab-03')
  await page.getByRole('button', { name: /执行通过/ }).click()
  await page.getByRole('link', { name: 'lab-01 的同题历次提交' }).click()
  await expect(page.locator('tbody tr')).toHaveCount(2)
  await expect(page.locator('tbody')).toContainText('答案错误')
})
