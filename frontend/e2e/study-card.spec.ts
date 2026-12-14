import { expect, test } from '@playwright/test'
import { readFileSync } from 'node:fs'
import { studyCard } from '../src/studyCard'
import type { Report } from '../src/types'

test('复习卡不转储模型原文、诊断证据或未评分维度', () => {
  const report = {
    status:'PARTIAL', scoreValid:false, totalScore:0, verdict:'WA', evaluationId:55,
    judgeMode:'DOCKER', llmMode:'ONLINE', feedback:{summary:'private-answer'},
    primaryError:{category:'BOUNDARY_ERROR', subtype:'NUMERIC_OVERFLOW',
      verificationStatus:'POTENTIAL', reason:'private-reason', suggestion:'private-suggestion',
      evidence:['private-code'], caseIds:[43210]}, secondaryErrors:[],
  } as unknown as Report
  const card = studyCard(report, [{dimension:'correctness',score:0,maximum:50,basis:'private-basis'}],null,'求和',3)
  expect(card).not.toMatch(/private-|43210/)
  for (const phrase of ['无有效总分','功能正确性：0 / 50','逻辑结构：未评分','待核实','Docker 判题','在线模型配置']) {
    expect(card).toContain(phrase)
  }
})

test('学生可核对复习卡后离线下载，教师不显示学生复习卡', async ({ page }) => {
  await page.goto('/')
  await page.getByText('学生注册').click()
  await page.getByLabel('用户名').fill('study-card-user')
  await page.locator('input[type=password]').fill('student-study-pass')
  await page.getByRole('button', {name:'注册并登录'}).click()
  await page.getByRole('heading',{name:'整数求和'}).click()
  await page.getByText('载入边界错误示例').click()
  await page.getByRole('button',{name:'提交评测'}).click()
  await expect(page.getByTestId('total-score')).toHaveText('80')
  const reportUrl = page.url()
  await page.context().setOffline(true)
  const trigger = page.getByRole('button',{name:'复习卡',exact:true})
  const preview = page.locator('dialog[aria-labelledby="study-title"]')
  await expect(preview).toHaveCount(0)
  await trigger.click()
  const modal = page.getByRole('dialog',{name:'复习卡预览'})
  await expect(modal).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(preview).toHaveCount(0)
  await trigger.click()
  await modal.getByLabel('关闭复习卡').click()
  await expect(preview).toHaveCount(0)
  await trigger.click()
  await expect(modal).toBeVisible()
  if (process.env.STUDY_CARD_CAPTURE) await modal.screenshot({ path: process.env.STUDY_CARD_CAPTURE })
  await page.setViewportSize({width:360,height:700})
  expect(await modal.evaluate(el=>el.scrollWidth<=el.clientWidth)).toBe(true)
  const shown = await modal.locator('pre').textContent()
  const waiting = page.waitForEvent('download')
  await modal.getByText('下载 TXT').click()
  const file = await waiting
  await expect(preview).toHaveCount(0)
  expect(file.suggestedFilename()).toBe('codelens-study-'+reportUrl.split('/').pop()+'.txt')
  const body = readFileSync(await file.path(),'utf8').replace(/^\uFEFF/,'')
  expect(body).toBe(shown)
  expect(body).toContain('总分：80')
  expect(body).toContain('数值溢出')
  expect(body).toContain('模拟判题')
  expect(body).not.toMatch(/study-card-user|4000000000|#include|int main/)
  await page.context().setOffline(false)
  await page.setViewportSize({width:1280,height:800})
  page.once('dialog', dialog=>dialog.accept())
  await page.getByLabel('退出登录').click()
  await page.getByLabel('用户名').fill('teacher')
  await page.locator('input[type=password]').fill('teacher-test-pw')
  await page.getByRole('button',{name:'登录',exact:true}).click()
  await expect(page.getByRole('heading',{name:'整数求和'})).toBeVisible()
  await page.goto(reportUrl)
  await expect(page.getByText('发起复评')).toBeVisible()
  await expect(page.getByRole('button',{name:'复习卡',exact:true})).toHaveCount(0)
})
