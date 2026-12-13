import { expect, test, type Page } from '@playwright/test'

async function settings(page: Page) {
  const state = { revision: 1, testOk: false, saves: 0, tests: 0 }
  await page.route('**/api/v1/**', route => {
    const req = route.request()
    const path = new URL(req.url()).pathname
    if (path.endsWith('/auth/me')) return route.fulfill({ json: { id: 1, role: 'TEACHER', username: 'demo' } })
    if (path.endsWith('/auth/csrf')) return route.fulfill({ json: { token: 'fixture' } })
    if (path.endsWith('/model-settings/test')) {
      state.tests++
      return state.testOk ? route.fulfill({ status: 204 })
        : route.fulfill({ status: 502, json: { detail: '模型服务返回 HTTP 401' } })
    }
    if (path.endsWith('/model-settings')) {
      if (req.method() === 'PUT') {
        state.saves++
        if (req.postDataJSON().revision !== state.revision)
          return route.fulfill({ status: 409, json: { detail: '配置已更新' } })
      }
      return route.fulfill({ json: {
        revision: state.revision, mode: 'MOCK', hasKey: state.revision > 1,
        baseUrl: state.revision > 1 ? 'https://example.org' : '', model: state.revision > 1 ? 'other' : '',
      } })
    }
    return route.fulfill({ status: 404 })
  })
  await page.goto('/#/model-settings')
  await page.getByRole('button', { name: '填入 DeepSeek 配置' }).click()
  return {
    state, key: page.getByLabel('API Key', { exact: true }), address: page.getByLabel(/服务地址/),
    model: page.getByLabel('模型名称'), save: page.getByRole('button', { name: '保存配置' }),
    connect: page.getByRole('button', { name: '测试连接' }),
  }
}

test('预填不启用；连接失败保留输入，重试成功仍需单独保存', async ({ page }) => {
  const { state, key, address, model, save, connect } = await settings(page)
  await expect(address).toHaveValue('https://api.deepseek.com')
  await expect(model).toHaveValue('deepseek-flash')
  await expect(save).toBeDisabled()
  await key.fill('fixture-only')
  await connect.click()
  await expect(page.getByRole('alert')).toContainText('HTTP 401')
  await expect(key).toHaveValue('fixture-only')
  await expect(save).toBeDisabled()
  state.testOk = true
  await connect.click()
  await expect(page.getByRole('status')).toContainText('保存配置后才会启用')
  await expect(page.getByText('当前生效 · 模拟模式')).toBeVisible()
  await expect(save).toBeEnabled()
  expect(state.saves).toBe(0)
  await model.fill('changed')
  await expect(page.getByRole('status')).toHaveCount(0)
  await address.fill('https://example.org/v1/chat/completions')
  await expect(key).toHaveValue('')
  await key.fill('fixture-only')
  await expect(connect).toBeDisabled()
  await expect(save).toBeDisabled()
  await expect(page.getByRole('alert')).toContainText('请去掉')
  expect(state.tests).toBe(2)
})

test('保存冲突后可取消刷新保留输入，确认后读取新版并清除旧密钥', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  const { state, key, model, save } = await settings(page)
  await key.fill('fixture-only')
  state.revision++
  page.once('dialog', d => d.accept())
  await save.click()
  await expect(page.getByRole('alert')).toContainText('配置已更新')
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(390)
  const refresh = page.getByRole('button', { name: '读取最新配置' })
  page.once('dialog', d => d.dismiss())
  await refresh.click()
  await expect(key).toHaveValue('fixture-only')
  page.once('dialog', d => d.accept())
  await refresh.click()
  await expect(model).toHaveValue('other')
  await expect(key).toHaveValue('')
  await expect(save).toBeDisabled()
  expect(state.saves).toBe(1)
})
