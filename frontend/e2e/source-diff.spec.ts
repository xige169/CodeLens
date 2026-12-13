import { expect, test } from '@playwright/test'
import { sourceDiff } from '../src/sourceDiff'

test('源码差异保留空格与行号，忽略换行格式，限制大文件开销', () => {
  expect(sourceDiff('a\r\nb\r\nc', 'a\nx\nb\n c')).toEqual([
    { previous: 1, current: 1, text: 'a' },
    { current: 2, text: 'x' },
    { previous: 2, current: 3, text: 'b' },
    { previous: 3, text: 'c' },
    { current: 4, text: ' c' },
  ])
  expect(sourceDiff('a\n', 'a')).toEqual([{ previous: 1, current: 1, text: 'a' }, { previous: 2, text: '' }])
  expect(sourceDiff('\n'.repeat(2000), 'x')).toBeNull()
})

test('无分数也可按同题面回看源码、切换版本并继续修改', async ({ page }) => {
  await page.goto('/')
  await page.getByText('学生注册').click()
  await page.getByLabel('用户名').fill('diff-student')
  await page.locator('input[type=password]').fill('diff-test-pass')
  await page.getByRole('button', { name: '注册并登录' }).click()
  await page.getByRole('heading', { name: '整数求和' }).click()
  const compare = async () => {
    await page.getByRole('button', { name: '提交源码' }).click()
    await page.getByRole('button', { name: '对比历史源码' }).click()
  }
  for (const kind of ['逻辑', '编译', '边界']) {
    if (kind !== '逻辑') {
      await page.getByText('继续修改').click()
      page.once('dialog', dialog => dialog.accept())
    }
    await page.getByText('载入' + kind + '错误示例').click()
    await page.getByRole('button', { name: '提交评测' }).click()
    await expect(page.getByTestId('total-score')).toBeVisible()
    await compare()
    if (kind === '逻辑') await expect(page.getByText(/没有相同题面版本/)).toBeVisible()
    if (kind === '编译') await expect(page.locator('.add code')).toContainText(['cinn >>', 'cout << a + b;'])
  }
  await expect(page.locator('.remove code')).toContainText(['long long a, b;', 'cinn >>'])
  const picker = page.getByLabel('选择历史提交')
  await expect(picker.locator('option')).toHaveCount(2)
  await picker.selectOption({ index: 1 })
  await expect(page.locator('.remove code')).toContainText(['long long a, b;', 'cout << a - b;'])
  await expect(page.locator('.add code')).toContainText(['int a, b;', 'cout << a + b;'])
  if (process.env.CL_DIFF_SCREENSHOT) {
    await page.setViewportSize({ width: 1320, height: 960 })
    await page.evaluate(() => document.fonts.ready)
    await page.locator('.panel').filter({ has: picker }).screenshot({ path: process.env.CL_DIFF_SCREENSHOT, animations: 'disabled' })
  }
  await page.setViewportSize({ width: 360, height: 800 })
  await page.getByLabel('只看改动').check()
  await expect(page.locator('.diff code')).toHaveCount(4)
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(360)
  await page.getByRole('button', { name: '返回本次源码' }).click()
  await expect(page.getByLabel('提交源码')).toContainText('int a, b;')
  await page.getByText('继续修改').click()
  await expect(page.getByLabel('C++ 源码')).toContainText('cout << a + b;')
})

test('仅在展开后读取同人同版源码，拒绝不匹配的响应并允许重试', async ({ page }) => {
  const problem = { id: 1, revision: 2, title: '整数求和' }
  const entry = { id: 7, problemId: 1, revision: 2, studentId: 12, createdAt: '2026-12-12T10:00:00', status: 'COMPLETED' }
  const current = { ...entry, id: 10, problem, sourceCode: 'int main() {}', createdAt: '2026-12-13T09:00:00' }
  const report = { ...entry, submissionId: 10, evaluationId: 11, secondaryErrors: [], ruleVersion: 'v1' }
  const api: Record<string, unknown> = {
    '/auth/me': { id: 12, username: 'diff', role: 'STUDENT' },
    '/evaluations/11/status': report, '/evaluations/11': report, '/evaluations/11/dimensions': [],
    '/submissions/10': current, '/error-categories': { version: 'v1' }, '/evaluation-standards': { version: 'v1' },
    '/submissions': { items: [{ ...entry, id: 9, studentId: 13 }, { ...entry, id: 8, revision: 1 }, entry] },
  }
  const calls: string[] = []
  await page.route('**/api/v1/**', route => {
    const path = new URL(route.request().url()).pathname.slice('/api/v1'.length)
    if (path.startsWith('/submissions') && path !== '/submissions/10') calls.push(path)
    if (path === '/submissions/7') return route.fulfill({ json: calls.length === 2
      ? { ...entry, problem, studentId: 13, sourceCode: 'foreign-source' }
      : { ...entry, problem, sourceCode: current.sourceCode } })
    return path in api ? route.fulfill({ json: api[path] }) : route.fulfill({ status: 404 })
  })
  await page.goto('/#/evaluations/11')
  await page.getByRole('button', { name: '提交源码' }).click()
  expect(calls).toEqual([])
  await page.getByRole('button', { name: '对比历史源码' }).click()
  await expect(page.getByRole('alert')).toContainText('不匹配')
  await expect(page.getByLabel('选择历史提交').locator('option')).toHaveCount(1)
  await expect(page.locator('body')).not.toContainText('foreign-source')
  await page.getByRole('button', { name: '重试' }).click()
  await expect(page.getByText(/两次提交的源码相同/)).toBeVisible()
  expect(calls).toEqual(['/submissions', '/submissions/7', '/submissions/7'])
})
