import { expect, test, type Page } from '@playwright/test'

async function workspace(page: Page) {
  const session = { id: 1, revision: 1, accepted: false, signedIn: true }
  const student = () => ({ id: session.id, role: 'STUDENT', username: 'student' })
  await page.route('**/api/v1/**', route => {
    const path = new URL(route.request().url()).pathname
    if (path.endsWith('/auth/me')) return session.signedIn
      ? route.fulfill({ json: student() })
      : route.fulfill({ status: 401 })
    if (path.endsWith('/auth/csrf')) return route.fulfill({ json: { token: 'fixture' } })
    if (path.endsWith('/auth/logout')) {
      session.signedIn = false
      return route.fulfill({ status: 204 })
    }
    if (path.endsWith('/auth/login')) {
      session.signedIn = true
      return route.fulfill({ json: student() })
    }
    if (path.endsWith('/samples')) return route.fulfill({ json: [] })
    if (path.endsWith('/submission-options')) return route.fulfill({ json: { judgeMode: 'DOCKER', llmMode: 'MOCK', examples: [] } })
    if (path.endsWith('/submissions/5')) return route.fulfill({ json: { id: 5, sourceCode: '// original', problem: { id: 1, revision: 1 } } })
    if (path.endsWith('/submissions')) return session.accepted
      ? route.fulfill({ json: { evaluationId: 10 } })
      : route.fulfill({ status: 500, json: { detail: '提交失败' } })
    if (path.includes('/problems/')) return route.fulfill({ json: {
      id: Number(path.split('/').pop()), title: '练习', revision: session.revision,
    } })
    return route.fulfill({ status: 404 })
  })
  await page.goto('/#/problems/1')
  const editor = page.getByLabel('C++ 源码')
  await editor.click()
  await page.keyboard.insertText('// draft')
  return { session, editor }
}

test('刷新和切题可恢复草稿，区分账号和历史提交，旧题面有提示', async ({ page }) => {
  const { session, editor } = await workspace(page)
  await page.goto('/#/problems/2')
  await expect(editor).not.toContainText('// draft')
  await page.goto('/#/problems/1?from=5')
  await expect(editor).toContainText('// original')
  session.id = 2
  await page.goto('/#/problems/1')
  await page.reload()
  await expect(editor).toContainText('include')
  await expect(editor).not.toContainText('// draft')
  session.id = 1
  session.revision++
  await page.reload()
  await expect(editor).toContainText('// draft')
  await expect(page.getByText(/草稿来自旧版/)).toBeVisible()
  page.once('dialog', dialog => dialog.accept())
  await page.getByText('丢弃草稿').click()
  await page.reload()
  await expect(editor).toContainText('include')
  await expect(editor).not.toContainText('// draft')
})

test('提交失败保留，服务接受后清除', async ({ page }) => {
  const { session, editor } = await workspace(page)
  await page.getByText('提交评测').click()
  await expect(page.getByRole('alert')).toContainText('提交失败')
  await page.reload()
  await expect(editor).toContainText('// draft')
  session.accepted = true
  await page.getByText('提交评测').click()
  await expect(page).toHaveURL(/evaluations\/10$/)
  await page.goto('/#/problems/1')
  await expect(editor).toContainText('include')
  await expect(editor).not.toContainText('// draft')
})

test('主动退出清除本人草稿', async ({ page }) => {
  const { editor } = await workspace(page)
  await expect(page.getByText(/草稿已暂存/)).toBeVisible()
  await page.route('**/api/v1/auth/logout', route => route.fulfill({ status: 500, json: { detail: '退出失败' } }), { times: 1 })
  page.once('dialog', dialog => dialog.accept())
  await page.getByLabel('退出登录').click()
  await expect(page.getByRole('alert')).toContainText('退出失败')
  await page.reload()
  await expect(editor).toContainText('// draft')
  page.once('dialog', dialog => dialog.accept())
  await page.getByLabel('退出登录').click()
  await expect(page.getByText('欢迎回来')).toBeVisible()
  await page.getByLabel('用户名').fill('student')
  await page.locator('input[type=password]').fill('synthetic-test-password')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByLabel('退出登录')).toBeVisible()
  await page.goto('/#/problems/1')
  await expect(editor).toContainText('include')
  await expect(editor).not.toContainText('// draft')
})

test('禁用存储时提示并保留离开确认', async ({ page }) => {
  await page.addInitScript(() => { Storage.prototype.setItem = () => { throw new Error('blocked') } })
  const { editor } = await workspace(page)
  await expect(page.getByRole('alert')).toContainText('无法同步')
  page.once('dialog', dialog => dialog.dismiss())
  await page.getByText('本题提交').click()
  await expect(editor).toContainText('// draft')
})

test('队列达到个人上限时提示未提交，草稿可恢复且不自动重试', async ({ page }) => {
  const { editor } = await workspace(page)
  let attempts = 0
  await page.route('**/api/v1/submissions', route => {
    attempts++
    return route.fulfill({ status: 429, json: { detail: '本次未提交，请到提交记录查看进度，完成后再试。' } })
  })
  await page.getByText('提交评测').click()
  await expect(page.getByRole('alert')).toContainText('本次未提交')
  await page.reload()
  await expect(editor).toContainText('// draft')
  expect(attempts).toBe(1)
})

test('切换题目后收到上一题的回执，不跳走也不覆盖新草稿', async ({ page }) => {
  const { editor } = await workspace(page)
  let release!: () => void
  const delayed = new Promise<void>(resolve => { release = resolve })
  await page.route('**/api/v1/submissions', async route => {
    await delayed
    await route.fulfill({ json: { evaluationId: 10 } })
  })
  const sent = page.waitForRequest('**/api/v1/submissions')
  await page.getByText('提交评测').click()
  await sent
  await page.goto('/#/problems/2')
  await expect(editor).not.toContainText('// draft')
  await editor.click()
  await page.keyboard.insertText('// next')
  const received = page.waitForResponse('**/api/v1/submissions')
  release()
  await (await received).finished()
  await expect(editor).toContainText('// next')
  await page.reload()
  await expect(page).toHaveURL(/problems\/2$/)
  await expect(editor).toContainText('// next')
})
