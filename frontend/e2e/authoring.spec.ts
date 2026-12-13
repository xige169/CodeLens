import { expect, test, type Page } from '@playwright/test'

const normal = { kind: 'NORMAL', inputData: '3 4\n', expectedOutput: '7\n', feature: '正整数', visible: false }
const boundary = { kind: 'BOUNDARY', inputData: '0 0\n', expectedOutput: '0\n' }

async function edit(page: Page) {
  const writes: unknown[] = []
  const state = { fail: false }
  await page.route('**/api/v1/**', route => {
    const path = new URL(route.request().url()).pathname
    if (path.endsWith('/auth/me')) return route.fulfill({ json: { id: 1, username: 'teacher', role: 'TEACHER' } })
    if (path.endsWith('/auth/csrf')) return route.fulfill({ json: { token: 'fixture' } })
    if (route.request().method() === 'PUT') {
      writes.push(route.request().postDataJSON())
      return state.fail ? route.fulfill({ status: 500, json: { detail: '保存失败' } }) : route.fulfill({ status: 204 })
    }
    if (path.endsWith('/reference')) return route.fulfill({ json: { referenceCode: 'int main() {}' } })
    if (path.endsWith('/test-cases')) return route.fulfill({ json: [normal] })
    if (path.endsWith('/problems/1')) return route.fulfill({ json: {
      id: 1, title: '两数之和', description: '计算两个整数之和', inputSpec: '两个整数', outputSpec: '一个整数',
      difficulty: 'EASY', status: 'DRAFT', timeLimitMs: 1000, memoryMb: 256, revision: 1,
    } })
    return route.fulfill({ status: 404 })
  })
  await page.goto('/#/problems/1/edit')
  await page.getByRole('button', { name: /测试用例/ }).click()
  await page.getByText('批量导入 JSON').click()
  const upload = (rows: unknown[]) => page.getByLabel(/选择 UTF-8/).setInputFiles({
    name: 'sum-cases.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify(rows)),
  })
  return { writes, state, upload }
}

test('整批校验、明确确认公开、撤回只移除追加项', async ({ page }) => {
  const { writes, upload } = await edit(page)
  await upload([boundary, { ...normal, visible: 'false' }])
  await expect(page.getByRole('alert')).toContainText('第 2 条')
  await upload(Array(100).fill(boundary))
  await expect(page.getByRole('alert')).toContainText('99 条')
  await upload([boundary, { ...normal, visible: true, inputData: '1 2', expectedOutput: '3' }])
  const append = page.getByRole('button', { name: '追加到草稿' })
  await expect(append).toBeDisabled()
  await page.getByText('逐条核对输入、输出和摘要').click()
  await expect(page.locator('.preview pre').nth(2)).toHaveText('1 2')
  await page.getByText('逐条核对输入、输出和摘要').click()
  await page.getByLabel(/确认向学生公开第 2 条/).check()
  await append.click()
  await expect(page.getByLabel('输入数据')).toHaveCount(3)
  expect(await page.evaluate(() => window.dispatchEvent(new Event('beforeunload', { cancelable: true })))).toBe(false)
  await page.getByText('添加用例').click()
  page.once('dialog', dialog => dialog.accept())
  await page.getByText('撤回最近导入').click()
  await expect(page.getByLabel('输入数据')).toHaveCount(2)
  await expect(page.getByLabel('输入数据').first()).toHaveValue(normal.inputData)
  expect(writes).toEqual([])
})

test('跨页签独立保存、筛选不漏写、保存失败保留未保存项', async ({ page }) => {
  const { writes, state, upload } = await edit(page)
  await page.getByLabel('按可见性筛选').selectOption('true')
  await upload([boundary])
  await page.getByText('追加到草稿').click()
  await expect(page.getByLabel('输入数据').last()).toBeVisible()
  await page.getByText('题面信息').click()
  await page.getByLabel('题目名称').fill('求和练习')
  await page.getByText(/测试用例 \(/).click()
  await page.getByLabel('按类别筛选').selectOption('BOUNDARY')
  state.fail = true
  await page.getByText('保存全部用例').click()
  await expect(page.getByRole('alert')).toContainText('保存失败')
  await expect(page.getByLabel('输入数据').last()).toHaveValue(boundary.inputData)
  state.fail = false
  await page.getByText('保存全部用例').click()
  await expect(page.getByRole('status')).toContainText('已保存')
  await expect(page.getByText('发布题目')).toBeDisabled()
  expect(writes[1]).toEqual([normal, { ...boundary, visible: false, feature: null }])
  await page.getByText(/题面信息/).click()
  await expect(page.getByLabel('题目名称')).toHaveValue('求和练习')
  await page.getByText('保存题面').click()
  await expect(page.getByText('发布题目')).toBeEnabled()
  expect(await page.evaluate(() => window.dispatchEvent(new Event('beforeunload', { cancelable: true })))).toBe(true)
})
