import type { CaseInput } from './types'

const keys = new Set(['kind', 'visible', 'inputData', 'expectedOutput', 'feature'])

export function parseCases(text: string, available: number): CaseInput[] {
  let rows: unknown
  try {
    rows = JSON.parse(text)
  } catch {
    throw new Error('JSON 格式错误，请检查引号、逗号和换行转义。')
  }
  if (!Array.isArray(rows) || !rows.length) throw new Error('请提供至少包含一条用例的 JSON 数组。')
  if (rows.length > available) throw new Error(`本次有 ${rows.length} 条，当前最多还可追加 ${available} 条。`)
  return rows.map((row, index) => {
    const prefix = `第 ${index + 1} 条：`
    if (!row || typeof row !== 'object' || Array.isArray(row) || Object.keys(row).some(k => !keys.has(k))) {
      throw new Error(prefix + '需为用例对象，字段请与模板保持一致。')
    }
    const { kind, visible = false, inputData, expectedOutput, feature = null } = row
    if (kind !== 'NORMAL' && kind !== 'BOUNDARY') throw new Error(prefix + 'kind 只接受 NORMAL 或 BOUNDARY。')
    if (typeof visible !== 'boolean') throw new Error(prefix + 'visible 请填 true 或 false，不要加引号。')
    for (const [name, value] of Object.entries({ inputData, expectedOutput })) {
      if (typeof value !== 'string' || value.length > 65536) throw new Error(prefix + name + ' 必须是最多 65536 字符的字符串。')
    }
    if (feature !== null && (typeof feature !== 'string' || feature.length > 120 || /[\r\n]/.test(feature))) {
      throw new Error(prefix + 'feature 需为不超过 120 字符的单行摘要或 null。')
    }
    return { kind, visible, inputData, expectedOutput, feature }
  })
}
