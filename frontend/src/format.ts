import type { DimensionName, Modes } from './types'

export const dimensions: Record<DimensionName, string> = {
  correctness: '功能正确性', boundary: '边界意识', logic: '逻辑结构', quality: '代码质量',
}
export const statuses: Record<string, string> = {
  PENDING: '等待处理', COMPILING: '编译中', RUNNING: '执行测试中', EVALUATING: '智能评测中',
  COMPLETED: '已完成', PARTIAL: '部分完成', FAILED: '评测失败',
}
export const verdicts: Record<string, string> = {
  AC: '通过', WA: '答案错误', CE: '编译错误', RE: '运行错误', TLE: '运行超时',
  MLE: '内存超限', OLE: '输出超限', SYSTEM_ERROR: '系统错误', NOT_RUN: '未执行',
}
export const stages = { DRAFT: '草稿', PUBLISHED: '已发布', OFFLINE: '已下架' }
export const difficulties: Record<string, string> = { EASY: '简单', MEDIUM: '中等', HARD: '困难' }
export const kindName = (kind: string) => kind === 'NORMAL' ? '普通' : '边界'
export const simulated = (modes: Modes) => modes.judgeMode === 'MOCK' || modes.llmMode === 'MOCK'
export const dateTime = (date: string) => date.slice(0, 19).replace('T', ' ')
export const terminal = (status: string) => ['COMPLETED', 'PARTIAL', 'FAILED'].includes(status)
