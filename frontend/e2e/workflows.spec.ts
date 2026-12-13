import { expect, test, type Page } from '@playwright/test'
import { readFileSync } from 'node:fs'

const password = 'teacher-test-pw'
async function signIn(page: Page, username = 'teacher') {
  await page.goto('/')
  if (username !== 'teacher') await page.getByText('学生注册').click()
  await page.getByLabel('用户名').fill(username)
  await page.locator('input[type=password]').fill(password)
  await page.getByRole('button', { name: username === 'teacher' ? '登录' : '注册并登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '整数求和' })).toBeVisible()
}

async function signOut(page: Page) {
  page.once('dialog', dialog => dialog.accept())
  await page.getByLabel('退出登录').click()
  await expect(page.getByText('欢迎回来')).toBeVisible()
}

async function submit(page: Page) {
  await page.getByRole('button', { name: '提交评测' }).click()
  await expect(page).toHaveURL(/evaluations\/\d+$/)
}

async function downloadSummary(page: Page) {
  const pending = page.waitForEvent('download')
  await page.getByRole('button', { name: '导出评测摘要' }).click()
  const download = await pending
  const id = page.url().split('/').pop()
  expect(download.suggestedFilename()).toBe(`codelens-evaluation-${id}.json`)
  return JSON.parse(readFileSync(await download.path(), 'utf8'))
}

test('学生提交、隐藏用例权限、教师复评与多轮历史', async ({ page }) => {
  await signIn(page, 'boundary-student')
  await page.getByLabel('搜索题目').fill('求和')
  await page.getByRole('button', { name:'搜索' }).click()
  await expect(page.getByText('共 1 道题目')).toBeVisible()
  await page.getByText('整数求和').click()
  await page.getByText('载入边界错误示例').click()
  await submit(page)
  await expect(page.getByTestId('total-score')).toHaveText('80')
  await expect(page.getByText('边界错误 · 数值溢出')).toBeVisible()
  await page.getByText('查看评分依据').click()
  await expect(page.getByText('普通测试通过 2/2')).toBeVisible()
  const original = page.url()
  const summary = await downloadSummary(page)
  expect(summary).toEqual({
    schemaVersion: '1.0', evaluationId: Number(original.split('/').pop()), submissionId: expect.any(Number),
    problemId: expect.any(Number), revision: 2, status: 'COMPLETED', verdict: 'WA',
    scoreValid: true, totalScore: 80, scores: { correctness: 50, boundary: 10, logic: 10, quality: 10 },
    diagnosticValid: true, primaryError: { category: 'BOUNDARY_ERROR', subtype: 'NUMERIC_OVERFLOW' },
    judgeMode: 'MOCK', llmMode: 'MOCK', simulated: true, ruleVersion: expect.any(String),
    promptVersion: expect.any(String), reportPath: '/' + new URL(original).hash,
  })
  await page.reload()
  await page.getByText('测试详情').click()
  await expect(page.getByText('隐藏', {exact:true})).toHaveCount(3)
  await expect(page.getByText('4000000000', {exact:true})).toHaveCount(0)
  await expect(page.getByText('实际输出')).toHaveCount(1)
  await page.getByText('题目快照').click()
  await expect(page.getByText('提交时的参考答案')).toHaveCount(0)
  await page.getByText('提交记录').click()
  await page.getByText('更多筛选').click()
  await page.getByLabel('已确认的错误类型').selectOption('BOUNDARY_ERROR')
  await page.getByLabel('评分有效性').selectOption('true')
  await page.getByRole('button',{name:'查询'}).click()
  await expect(page.locator('tbody')).toContainText('80')
  await signOut(page)
  await signIn(page, 'other-student')
  await page.goto(original)
  await expect(page.getByRole('alert')).toContainText('记录不存在')
  await signOut(page)
  await signIn(page)
  await page.goto(original)
  await page.getByText('测试详情').click()
  await expect(page.getByText('4000000000', {exact:true})).toBeVisible()
  await page.getByText('题目快照').click()
  await expect(page.getByText('提交时的参考答案')).toBeVisible()
  expect(await downloadSummary(page)).toEqual(summary)
  page.once('dialog', dialog => dialog.accept())
  await page.getByText('发起复评').click()
  await expect(page).not.toHaveURL(original)
  await expect(page.getByTestId('total-score')).toHaveText('80')
  const repeated = await downloadSummary(page)
  expect(repeated.submissionId).toBe(summary.submissionId)
  expect(repeated.evaluationId).not.toBe(summary.evaluationId)
  await page.getByText('本次提交的全部评测').click()
  await expect(page.locator('tbody tr')).toHaveCount(2)
  await page.getByText('查看报告').last().click()
  await expect(page).toHaveURL(original)
})

test('教师更新题目后拒绝旧版提交，学生可保留源码更新题面', async ({ page, browser, baseURL }) => {
  await signIn(page, 'revision-student')
  await page.getByRole('heading', { name: '绝对值' }).click()
  await page.getByText('载入逻辑错误示例').click()
  const source = await page.locator('.cm-content').innerText()

  const teacher = await browser.newPage({ baseURL })
  await signIn(teacher)
  await teacher.getByRole('heading', { name: '绝对值' }).click()
  await teacher.getByLabel('题目描述').fill('求输入整数的绝对值。')
  teacher.once('dialog', dialog => dialog.accept())
  await teacher.getByRole('button', { name: '保存题面' }).click()
  await expect(teacher.getByRole('status')).toContainText('已保存')
  await teacher.close()

  await page.getByRole('button', { name: '提交评测' }).click()
  await expect(page.getByRole('alert')).toContainText('题目版本已更新')
  await page.getByRole('button', { name: '更新题面' }).click()
  await expect(page.getByText('求输入整数的绝对值。')).toBeVisible()
  expect(await page.locator('.cm-content').innerText()).toBe(source)
  await expect(page.getByRole('button', { name: '提交评测' })).toBeDisabled()
  await expect(page.getByText('当前题目版本没有模拟数据', { exact: false })).toBeVisible()
})

test('教师从草稿到发布、修改用例与下架', async ({ page }) => {
  await signIn(page)
  await page.getByText('新建题目').click()
  await page.getByLabel('题目名称').fill('复述输入')
  await page.getByLabel('题目描述').fill('输出读入的数字')
  await page.getByLabel('输入格式').fill('一个整数')
  await page.getByLabel('输出格式').fill('同一个整数')
  await page.getByRole('button', { name: '创建草稿' }).click()
  await expect(page.getByText('发布题目')).toBeDisabled()
  await page.getByRole('button',{name:'参考答案'}).click()
  await page.locator('.cm-content').click()
  await page.keyboard.insertText('int main() { return 0; }')
  await page.getByText('保存参考答案').click()
  await expect(page.getByRole('status')).toContainText('已保存')
  await page.getByRole('button',{name:/测试用例/}).click()
  for (const value of ['5','0']) {
    await page.getByText('添加用例').click()
    await page.getByLabel('输入数据').last().fill(value)
    await page.getByLabel('预期输出').last().fill(value)
  }
  await page.getByLabel('公开样例').first().check()
  await page.getByLabel('用例类别').last().selectOption('BOUNDARY')
  await page.getByText('保存全部用例').click()
  await page.getByText('发布题目').click()
  await expect(page.getByText('题目已发布')).toBeVisible()
  await page.reload()
  await page.getByRole('button',{name:/测试用例/}).click()
  await page.getByLabel('按可见性筛选').selectOption('false')
  await expect(page.locator('textarea:visible')).toHaveCount(2)
  await page.getByLabel('特征摘要').last().fill('零值')
  page.once('dialog', dialog => dialog.accept())
  await page.getByText('保存全部用例').click()
  await expect(page.getByRole('status')).toContainText('已保存')
  page.once('dialog', dialog => dialog.accept())
  await page.getByText('下架题目').click()
  await expect(page.getByText('题目已下架')).toBeVisible()
  await page.getByRole('button',{name:'删除'}).click()
  await page.getByText('保存全部用例').click()
  await expect(page.getByRole('status')).toContainText('已保存')
  await page.reload()
  await expect(page.getByRole('button',{name:'测试用例 (1)'})).toBeVisible()
  await expect(page.getByText('发布题目')).toBeDisabled()
})

test('移动端编译错误不显示零分，未命中模拟数据时提示系统失败', async ({ page }) => {
  await page.setViewportSize({width:390,height:844})
  await signIn(page, 'compile-student')
  await page.getByText('整数求和').click()
  await page.getByText('载入编译错误示例').click()
  await submit(page)
  await expect(page.getByTestId('total-score')).toHaveText('—')
  await expect(page.getByText('无综合评分')).toBeVisible()
  await expect(page.getByText('编译信息',{exact:true})).toBeVisible()
  await expect(page.getByText('教学反馈')).toBeVisible()
  await page.route('**/api/v1/integrations/evaluations/*', route => route.fulfill({ status: 503 }), { times: 1 })
  await page.getByRole('button', { name: '导出评测摘要' }).click()
  await expect(page.getByRole('alert')).toContainText('导出失败')
  expect(await downloadSummary(page)).toMatchObject({
    verdict: 'CE', scoreValid: false, totalScore: null,
    scores: { correctness: null, boundary: null, logic: null, quality: null },
  })
  await expect(page.getByRole('alert')).toHaveCount(0)
  await page.getByText('提交源码').scrollIntoViewIfNeeded()
  await expect(page.getByText('提交源码')).toBeInViewport()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(390)
  await page.getByText('继续修改').click()
  await expect(page.locator('.cm-content')).toContainText('cinn')
  page.once('dialog', dialog => dialog.accept())
  await page.getByText('重置').click()
  await submit(page)
  await expect(page.getByRole('alert')).toContainText('模拟数据')
  await expect(page.getByRole('alert')).toContainText('未编译源码')
  await expect(page.getByTestId('total-score')).toHaveCount(0)
  await page.getByText('提交记录').click()
  await expect(page.getByText('查看报告').first()).toBeInViewport()
  await page.getByText('评分标准').click()
  await expect(page.getByText('功能正确性 · 50 分')).toBeVisible()
})

// 双 Mock 不会产生这两种结果，仅替换浏览器收到的评分字段，不更改服务端记录。
test('部分评分保留规则分，有效的零分照常显示', async ({ page }) => {
  await signIn(page, 'score-student')
  await page.getByText('整数求和').click()
  await page.getByText('载入边界错误示例').click()
  let partial = true
  await page.route(/\/api\/v1\/evaluations\/\d+$/, async route => {
    const response = await route.fetch()
    const report = await response.json()
    await route.fulfill({ response, json: {
      ...report, status: partial ? 'PARTIAL' : 'COMPLETED', scoreValid: !partial,
      totalScore: partial ? null : 0, feedback: null, failure: partial ? '模型反馈不可用' : null,
    } })
  })
  await page.route(/\/api\/v1\/evaluations\/\d+\/dimensions$/, async route => {
    const response = await route.fetch()
    const rows = await response.json()
    for (const row of rows) {
      if (!partial) row.score = 0
      else if (row.dimension === 'logic' || row.dimension === 'quality') row.score = null
    }
    await route.fulfill({ response, json: rows })
  })
  await submit(page)
  await expect(page.getByText('部分完成')).toBeVisible()
  await expect(page.getByTestId('total-score')).toHaveText('—')
  await expect(page.locator('.metric b')).toHaveText(['50','10','—','—'])
  partial = false
  await page.reload()
  await expect(page.getByTestId('total-score')).toHaveText('0')
  await expect(page.locator('.metric b')).toHaveText(['0','0','0','0'])
})

test('缺失历史规则时仍展示原分数与诊断编码', async ({ page }) => {
  await signIn(page, 'archive-student')
  await page.getByText('整数求和').click()
  await page.getByText('载入边界错误示例').click()
  await page.route(/\/api\/v1\/evaluations\/\d+$/, async route => {
    const response = await route.fetch()
    await route.fulfill({ response, json: { ...await response.json(), ruleVersion: 'archived' } })
  })
  await submit(page)
  await expect(page.getByText('规则 archived 资料不完整', { exact: false })).toBeVisible()
  await expect(page.getByTestId('total-score')).toHaveText('80')
  await expect(page.getByText('BOUNDARY_ERROR · NUMERIC_OVERFLOW')).toBeVisible()
  await page.getByText('查看评分依据').click()
  await expect(page.getByText(/^algorithm ·/)).toBeVisible()
})

test('教师配置在线模型、保留密钥与恢复模拟，学生无权访问', async ({ page }) => {
  await signIn(page)
  await page.getByRole('link', { name: '模型接入' }).click()
  await expect(page.getByText('当前生效 · 模拟模式')).toBeVisible()
  await page.getByRole('radio', { name: /在线模型/ }).check()
  await page.getByLabel(/服务地址/).fill('https://example.org/v1')
  await page.getByLabel('模型名称').fill('demo-chat')
  const key = page.getByLabel('API Key', { exact: true })
  await key.fill('ui-test-secret')
  await expect(key).toHaveAttribute('type', 'password')
  await page.getByRole('button', { name: '查看密钥' }).click()
  await expect(key).toHaveAttribute('type', 'text')
  await expect(key).toHaveValue('ui-test-secret')
  await page.getByRole('button', { name: '隐藏密钥' }).click()
  page.once('dialog', dialog => dialog.accept())
  await page.getByRole('button', { name: '保存配置' }).click()
  await expect(page.getByText('当前生效 · 在线模型')).toBeVisible()
  await page.reload()
  await expect(key).toHaveValue('')
  await expect(key).toHaveAttribute('placeholder', '••••••••••••••••')
  const reveal = page.waitForResponse(r => r.url().includes('/model-settings/reveal'))
  await page.getByRole('button', { name: '查看密钥' }).click()
  expect((await reveal).headers()['cache-control']).toContain('no-store')
  await expect(key).toHaveValue('ui-test-secret')
  await expect(page.getByRole('button', { name: '保存配置' })).toBeDisabled()
  await page.getByRole('button', { name: '隐藏密钥' }).click()
  await expect(key).toHaveValue('')
  await expect(key).toHaveAttribute('type', 'password')
  await expect(page.getByLabel('模型名称')).toHaveValue('demo-chat')
  await page.getByRole('radio', { name: /模拟模式/ }).check()
  await page.getByRole('button', { name: '保存配置' }).click()
  await expect(page.getByText('当前生效 · 模拟模式')).toBeVisible()
  await expect(page.getByRole('button', { name: '测试连接' })).toBeEnabled()
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(390)
  page.once('dialog', dialog => dialog.accept())
  await page.getByRole('button', { name: '清除接入配置' }).click()
  await expect(page.getByText(/配置已清除/)).toBeVisible()
  await signOut(page)
  await signIn(page, 'model-student')
  await expect(page.getByRole('link', { name: '模型接入' })).toHaveCount(0)
  await page.goto('/#/model-settings')
  await expect(page.getByText(/当前账号无法访问/)).toBeVisible()
})
