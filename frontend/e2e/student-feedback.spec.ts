import { expect, test, type Page } from '@playwright/test'

// Synthetic records exercise mixed modes, long files and invalid historical line numbers.
async function practice(page: Page, replay: boolean) {
  const problem = {
    title: '区间求和', id: 1, revision: 2, difficulty: 'EASY', timeLimitMs: 1000, memoryMb: 128,
    description: '计算给定闭区间内所有整数的和。', inputSpec: '两个整数 a 和 b。', outputSpec: '输出区间和。',
  }
  const sourceCode = [
    '#include <iostream>', 'using namespace std;', '', 'int main() {', '    int a, b;', '    cin >> a >> b;',
    '    long long sum = 0;', '    for (int i = a; i < b; ++i)', '        sum += i;', '    cout << sum;',
    '    return 0;', '}',
  ].join('\n')
  const options = { judgeMode: replay ? 'MOCK' : 'DOCKER', llmMode: 'MOCK',
    examples: replay ? [{ kind: 'LOGIC', sourceCode }] : [] }
  const location = { startLine: 8, endLine: 9 }
  const tag = {
    category: 'LOGIC_ERROR', subtype: 'OFF_BY_ONE', location, evidence: ['for (int i = a; i < b; ++i)'],
    reason: '循环没有处理右端点。', suggestion: '用两个端点相等的输入检查循环是否至少执行一次。', source: 'RULE',
  }
  const report = {
    ...options, evaluationId: 3, submissionId: 2, ruleVersion: 'v1', promptVersion: 'v1', verdict: 'WA',
    scoreValid: replay, status: replay ? 'COMPLETED' : 'PARTIAL', createdAt: '2026-12-13T10:00:00',
    primaryError: replay ? tag : null, secondaryErrors: [], totalScore: replay ? 65 : null,
    testSummary: { normalPassed: 3, normalTotal: 5, boundaryPassed: 1, boundaryTotal: 2 },
  }
  const submission = { sourceCode: replay ? sourceCode : '// source', problem, id: 2, createdAt: report.createdAt }
  const api: Record<string, unknown> = {
    '/auth/me': { id: 1, role: 'STUDENT', username: 'demo' }, '/auth/csrf': { token: 'fixture' },
    '/problems/1': problem, '/problems/1/samples': [], '/problems/1/submission-options': options,
    '/submissions/2': submission, '/evaluations/3/status': report, '/evaluations/3': report,
    '/evaluations/3/dimensions': ['correctness', 'boundary', 'logic', 'quality'].map((dimension, i) => ({
      dimension, maximum: [50,20,20,10][i], score: [30,10,replay ? 15 : null,replay ? 10 : null][i],
      basis: ['3/5','1/2','逻辑清晰','命名规范'][i],
    })),
    '/evaluation-standards': { version: 'v1' },
    '/error-categories': { version: 'v1', categories: { LOGIC_ERROR: { name: '逻辑错误', subtypes: { OFF_BY_ONE: '循环边界偏差' } } } },
    '/evaluations': { items: [{ ...report, id: 3, problemTitle: problem.title }], total: 1, page: 1, pageSize: 15 },
  }
  await page.route('**/api/v1/**', route => {
    const path = new URL(route.request().url()).pathname.slice('/api/v1'.length)
    if (path === '/submissions' && route.request().method() === 'POST') {
      submission.sourceCode = route.request().postDataJSON().sourceCode
      return route.fulfill({ json: { evaluationId: 3, submissionId: 2 } })
    }
    return path in api ? route.fulfill({ json: api[path] }) : route.fulfill({ status: 404 })
  })
  return { location, submission, sourceCode }
}

test('移动端跳转题面和编辑区，模拟提交后从诊断定位源码并继续修改', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  const { sourceCode, submission } = await practice(page, true)
  await page.goto('/#/problems/1')
  await page.getByText('跳到代码编辑区', { exact: false }).click()
  await expect(page.getByRole('region', { name: '代码编辑区' })).toBeFocused()
  await expect(page.getByText(/当前代码与公开示例不一致/)).toBeVisible()
  await page.getByText('载入逻辑错误示例').click()
  await expect(page.getByText(/当前代码与公开示例不一致/)).toHaveCount(0)
  await page.getByText(/返回题面/).click()
  await expect(page.getByRole('region', { name: '题面' })).toBeFocused()
  await page.getByRole('button', { name: '提交评测' }).click()
  await expect(page.getByText(/没有实际编译/)).toBeVisible()
  expect(submission.sourceCode).toBe(sourceCode)
  const locate = page.getByRole('button', { name: /定位源码/ })
  await locate.focus()
  await page.keyboard.press('Enter')
  const lines = page.locator('.diagnostic-line')
  await expect(lines).toHaveCount(2)
  await expect(lines.first()).toContainText('i < b')
  await expect(lines.last()).toContainText('sum += i')
  await expect(page.getByRole('button', { name: '返回诊断' })).toBeFocused()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(390)
  await page.keyboard.press('Enter')
  await expect(locate).toBeFocused()
  await page.getByRole('button', { name: '提交源码' }).click()
  await expect(page.getByLabel('提交源码')).toBeVisible()
  await expect(lines).toHaveCount(0)
  await page.getByText('继续修改').click()
  await expect(page.getByLabel('C++ 源码')).toContainText('i < b')
})

test('长代码定位自动滚动，历史越界位置不生成链接', async ({ page }) => {
  const { location, submission } = await practice(page, true)
  submission.sourceCode = '\n'.repeat(150) + submission.sourceCode
  location.startLine += 150
  location.endLine += 150
  await page.goto('/#/evaluations/3')
  const locate = page.getByRole('button', { name: /定位源码/ })
  await locate.click()
  await expect(page.locator('.diagnostic-line').first()).toBeInViewport()
  location.endLine = 999
  await page.reload()
  await expect(page.getByText('逻辑错误 · 循环边界偏差')).toBeVisible()
  await expect(locate).toHaveCount(0)
})

test('混合配置在历史和报告分别标明判题及模型来源，部分得分不误作零分', async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 800 })
  await practice(page, false)
  await page.goto('/#/evaluations')
  await expect(page.getByText('Docker 判题')).toBeVisible()
  await expect(page.getByText('模拟模型')).toBeVisible()
  await page.getByText('查看报告').click()
  await expect(page.getByText('Docker 判题')).toBeVisible()
  await expect(page.getByText('模拟模型')).toBeVisible()
  await expect(page.getByText(/不是零分/)).toBeVisible()
  await expect(page.getByTestId('total-score')).toHaveText('—')
  await expect(page.locator('.metric b')).toHaveText(['30','10','—','—'])
})
