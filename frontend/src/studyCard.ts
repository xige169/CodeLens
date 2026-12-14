import { dimensions, statuses, verdicts } from './format'
import type { Dimension, Dictionary, Report } from './types'

const hints: Record<string, string> = {
  NUMERIC_OVERFLOW: '写出中间结果的最大范围，检查运算前的类型转换，再试一组极值。',
  OFF_BY_ONE: '用长度为 1 和 2 的输入，逐步检查第一个和最后一个下标。',
  COMPILE_ERROR: '先修正第一处编译错误，重新编译后再处理剩余提示。',
  RUNTIME_ERROR: '缩小能触发异常的输入，逐行核对下标、除数和初始化。',
  LOGIC_ERROR: '手算一个最小例子，记录变量每一步的值，找到首次偏差。',
  BOUNDARY_ERROR: '按题目约束自拟最小值、最大值和临界值两侧的测试。',
  PERFORMANCE_ERROR: '按最大输入估算循环次数、内存和输出规模，再定位超限处。',
  IO_ERROR: '对照题面检查输入组数与输出格式，删除多余的调试信息。',
  STYLE_ERROR: '检查变量命名和重复逻辑，重构后重跑原有测试。',
}

// Only public labels, structured scores/counts and local hints. Never serialize free-form
// feedback, code, evidence, compiler output, case records or the raw API objects.
export function studyCard(report: Report, rows: Dimension[], dictionary: Dictionary | null,
                          title: string, revision: number): string {
  const status = statuses[report.status]
  const verdict = report.verdict && verdicts[report.verdict]
  const valid = report.status === 'COMPLETED' && report.scoreValid && Number.isFinite(report.totalScore)
  const lines = [
    'CodeLens · 复习卡',
    title.replace(/[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]/gu, ' ').slice(0, 160) + ' · v' + revision,
    '评测 #' + report.evaluationId + ' · ' + status + (verdict ? ' · ' + verdict : ''),
    (report.judgeMode === 'MOCK' ? '模拟判题（未实际执行）' : 'Docker 判题') + ' · ' +
      (report.llmMode === 'MOCK' ? '模拟模型' : '在线模型配置'),
    '',
    '总分：' + (valid ? report.totalScore : '无有效总分'),
  ]
  for (const [key, name] of Object.entries(dimensions)) {
    const row = rows.find(r => r.dimension === key)
    const scored = row && Number.isFinite(row.score) && Number.isFinite(row.maximum)
    lines.push(name + '：' + (scored ? row.score + ' / ' + row.maximum : '未评分'))
  }
  const summary = report.testSummary
  if (summary && report.verdict !== 'CE' && report.status !== 'FAILED') {
    lines.push('普通用例通过 ' + summary.normalPassed + '/' + summary.normalTotal +
      ' · 边界用例通过 ' + summary.boundaryPassed + '/' + summary.boundaryTotal)
  }
  lines.push('', '诊断与复习建议（按类型整理）')
  const tags = report.primaryError ? [report.primaryError, ...report.secondaryErrors] : report.secondaryErrors
  if (report.status === 'FAILED') lines.push('评测未完成，不计作学生错误。请先核对评测环境。')
  else {
    if (report.status === 'PARTIAL') lines.push('仅参考已评分的分项，未评分并非零分。')
    const issues = tags.filter(t => t.category !== 'NO_ERROR')
    for (const tag of issues.slice(0, 5)) {
      const category = dictionary?.categories[tag.category]
      const location = tag.location
      const line = location && Number.isSafeInteger(location.startLine) && location.startLine > 0
        ? ' · 第 ' + location.startLine + ' 行' : ''
      lines.push((tag.verificationStatus === 'CONFIRMED' ? '已确认' : '待核实') + ' · ' +
        (category?.subtypes[tag.subtype] || category?.name || '请查看原报告') + line)
      lines.push(Object.hasOwn(hints, tag.subtype) ? hints[tag.subtype] :
        Object.hasOwn(hints, tag.category) ? hints[tag.category] : '对照公开样例复现问题，记录实际与预期的差异。')
    }
    if (issues.length > 5) lines.push('只列前 5 项，其他诊断请查看原报告。')
    if (!issues.length) lines.push(report.verdict === 'AC'
      ? '执行结果为通过。再自拟一组边界输入，检查代码是否符合题目约束。'
      : '没有可展示的诊断，请对照原报告核对评测状态。')
  }
  lines.push('', '我的记录', '复现输入：', '修改思路：', '复测结果：')
  return lines.join('\n') + '\n'
}
