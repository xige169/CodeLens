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
  page.once('dialog', dialog => dialog.accept())
  await page.getByText('发起复评').click()
  await expect(page).not.toHaveURL(original)
  await expect(page.getByTestId('total-score')).toHaveText('80')
  await page.getByText('本次提交的全部评测').click()
  await expect(page.locator('tbody tr')).toHaveCount(2)
  await page.getByText('查看报告').last().click()
  await expect(page).toHaveURL(original)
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
  const fixtures = JSON.parse(readFileSync('../backend/src/main/resources/mock/fixtures.json','utf8'))
  const source = fixtures[0].examples.find((example: {kind:string}) => example.kind === 'CE').source
  await page.locator('.cm-content').click()
  await page.keyboard.press('ControlOrMeta+a')
  await page.keyboard.insertText(source)
  await submit(page)
  await expect(page.getByTestId('total-score')).toHaveText('—')
  await expect(page.getByText('无综合评分')).toBeVisible()
  await expect(page.getByText('编译信息',{exact:true})).toBeVisible()
  await expect(page.getByText('教学反馈')).toBeVisible()
  await page.getByText('提交源码').scrollIntoViewIfNeeded()
  await expect(page.getByText('提交源码')).toBeInViewport()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(390)
  await page.getByText('继续修改').click()
  await expect(page.locator('.cm-content')).toContainText('cinn')
  page.once('dialog', dialog => dialog.accept())
  await page.getByText('重置').click()
  await submit(page)
  await expect(page.getByRole('alert')).toContainText('模拟数据')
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
