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

test('教师批量导入真实保存后可发布，学生只能读取公开样例', async ({ page, browser, baseURL }) => {
  await page.goto('/')
  await page.getByLabel('用户名').fill('teacher')
  await page.locator('input[type=password]').fill('teacher-test-pw')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await page.getByText('新建题目').click()
  await page.getByLabel('题目名称').fill('批量导入验收')
  await page.getByLabel('题目描述').fill('输出两个整数的和')
  await page.getByLabel('输入格式').fill('两个整数')
  await page.getByLabel('输出格式').fill('一个整数')
  await page.getByRole('button', { name: '创建草稿' }).click()
  await expect(page).toHaveURL(/problems\/\d+\/edit$/)
  const id = page.url().match(/problems\/(\d+)\/edit$/)![1]

  await page.getByRole('button', { name: '参考答案' }).click()
  await page.locator('.cm-content').click()
  await page.keyboard.insertText('#include <iostream>\nint main(){long long x,y;std::cin>>x>>y;std::cout<<x+y;}')
  await page.getByText('保存参考答案').click()
  await expect(page.getByRole('status')).toContainText('已保存')
  await page.getByRole('button', { name: /测试用例/ }).click()
  await page.getByText('批量导入 JSON').click()
  const imported = [
    { ...normal, inputData: '3 4', expectedOutput: '7', visible: true },
    { ...boundary, inputData: '-5 5', expectedOutput: '0' },
  ]
  await page.getByLabel(/选择 UTF-8/).setInputFiles({
    name: 'cases.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify(imported)),
  })
  await page.getByLabel(/确认向学生公开第 1 条/).check()
  await page.getByText('追加到草稿').click()
  const audit = page.getByRole('region', { name: '整组检查' })
  await page.getByLabel('按可见性筛选').selectOption('true')
  await page.getByText('添加用例').click()
  await expect(page.getByLabel('公开样例', { exact: true }).last()).not.toBeChecked()
  await page.getByLabel('输入数据').last().fill('3 4')
  await page.getByLabel('预期输出').last().fill('8')
  await page.getByLabel('按类别筛选').selectOption('BOUNDARY')
  await page.getByLabel('按可见性筛选').selectOption('false')
  await expect(audit).toContainText('输出原文不同')
  await expect(audit).toContainText('隐藏输入也出现在公开样例中')
  await expect(audit).toContainText('普通 2 · 边界 1')
  if (process.env.CODELENS_CASE_AUDIT_SCREENSHOT) {
    await audit.evaluate(node => node.scrollIntoView({ block: 'center' }))
    await page.screenshot({ path: process.env.CODELENS_CASE_AUDIT_SCREENSHOT })
  }
  await audit.getByRole('button', { name: '定位第 3 条用例' }).click()
  await expect(page.getByLabel('输入数据').last()).toBeFocused()
  await expect(page.getByLabel('输入数据')).toHaveCount(3)
  await page.getByLabel('预期输出').last().fill('7')
  await expect(audit).toContainText('重复用例')
  await page.getByLabel('输入数据').last().fill('3 4 ')
  await expect(audit).not.toContainText('重复用例')
  await page.getByRole('button', { name: '删除', exact: true }).last().click()
  await expect(audit).toContainText('公开 1 · 隐藏 1')
  await page.getByRole('button', { name: '删除', exact: true }).last().click()
  const restore = page.getByRole('button', { name: '撤销删除' })
  await expect(restore).toBeFocused()
  if (process.env.CODELENS_CASE_RESTORE_SCREENSHOT) {
    await restore.evaluate(node => node.scrollIntoView({ block: 'center' }))
    await page.waitForTimeout(500)
    await page.screenshot({ path: process.env.CODELENS_CASE_RESTORE_SCREENSHOT })
  }
  await restore.press('Enter')
  await expect(page.getByLabel('输入数据').last()).toHaveValue('-5 5')
  await page.getByText('保存全部用例').click()
  await expect(page.getByRole('status')).toContainText('已保存')
  await page.reload()
  await page.getByRole('button', { name: '测试用例 (2)' }).click()
  await expect(page.getByLabel('输入数据').last()).toHaveValue('-5 5')
  await page.getByRole('button', { name: '发布题目' }).click()
  await expect(page.getByText('题目已发布')).toBeVisible()

  const student = await browser.newPage({ baseURL })
  try {
    await student.goto('/')
    await student.getByText('学生注册').click()
    await student.getByLabel('用户名').fill('case-import-learner')
    await student.locator('input[type=password]').fill('synthetic-student-pw')
    await student.getByRole('button', { name: '注册并登录', exact: true }).click()
    await expect(student.getByLabel('退出登录')).toBeVisible()
    const samples = await student.request.get(`/api/v1/problems/${id}/samples`)
    expect(samples.ok()).toBeTruthy()
    expect(await samples.json()).toMatchObject([{ inputData: '3 4', expectedOutput: '7' }])
  } finally {
    await student.close()
  }
})

test('折叠和按编号定位不改公开范围，快捷键只保存当前页签', async ({ page }) => {
  const { writes } = await edit(page)
  await page.getByText('题面信息').click()
  await page.getByLabel('题目名称').fill('未保存题面')
  await page.getByText(/测试用例 \(/).click()
  await page.getByText('添加用例').click()
  await page.getByLabel('输入数据').last().fill('2')
  await page.getByText('全部收起').click()
  await expect(page.getByLabel('输入数据').last()).toBeHidden()
  await page.getByLabel('跳转到用例 2').click()
  await expect(page.getByLabel('输入数据').last()).toBeFocused()
  await page.keyboard.press('Control+s')
  await expect(page.getByRole('status')).toContainText('已保存')
  expect(writes).toEqual([[normal, {kind:'NORMAL', inputData:'2', expectedOutput:'', visible:false, feature:''}]])
  await page.getByText('题面信息').click()
  await expect(page.getByLabel('题目名称')).toHaveValue('未保存题面')
})

test('误删可按逆序恢复原位、清除筛选，保存失败不丢撤销记录', async ({ page }) => {
  const { writes, state, upload } = await edit(page)
  await upload([boundary, { ...normal, inputData: '6 1' }])
  await page.getByText('追加到草稿').click()
  await page.getByLabel('输入数据').nth(1).fill('-4 4')
  await page.getByLabel('按类别筛选').selectOption('BOUNDARY')
  await page.getByRole('button', { name: '删除', exact: true }).click()
  const undo = page.getByRole('button', { name: '撤销删除' })
  await expect(undo).toBeVisible()
  await page.getByLabel('按类别筛选').selectOption('')
  await page.getByRole('button', { name: '删除', exact: true }).first().click()
  state.fail = true
  await page.getByText('保存全部用例').click()
  await expect(page.getByRole('alert')).toContainText('保存失败')
  await page.getByText('题面信息').click()
  await page.getByText(/测试用例 \(/).click()
  await undo.press('Enter')
  await expect(page.getByLabel('输入数据').first()).toHaveValue(normal.inputData)
  await page.getByLabel('按可见性筛选').selectOption('true')
  await undo.click()
  await expect(page.getByLabel('输入数据').nth(1)).toBeFocused()
  await expect(page.getByLabel('输入数据').nth(1)).toHaveValue('-4 4')
  await page.getByRole('button', { name: '删除', exact: true }).last().click()
  state.fail = false
  await page.getByText('保存全部用例').click()
  await expect(page.getByRole('status')).toContainText('已保存')
  await expect(undo).toHaveCount(0)
  expect(writes.at(-1)).toMatchObject([normal, { ...boundary, inputData: '-4 4', visible: false }])
})

test('手机选回非最近一条，撤回导入不复活已删批次', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  const { upload } = await edit(page)
  await upload([boundary, { ...normal, inputData: '1 6' }])
  await page.getByText('追加到草稿').click()
  const remove = page.getByRole('button', { name: '删除', exact: true })
  await remove.first().click()
  await remove.first().click()
  await page.getByLabel('选择要恢复的用例').selectOption('1')
  await page.getByRole('button', { name: '撤销删除' }).click()
  await expect(page.getByLabel('输入数据').first()).toHaveValue(normal.inputData)
  page.once('dialog', dialog => dialog.accept())
  await page.getByText('撤回最近导入').click()
  await expect(page.getByRole('button', { name: '撤销删除' })).toHaveCount(0)
  await expect(page.getByLabel('输入数据')).toHaveCount(1)
})
