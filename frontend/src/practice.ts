import type { Exercise } from './types'

export function practiceState(p: Exercise) {
  if (p.passed) return 'passed'
  if (p.inProgress) return 'pending'
  if (p.simulatedPass) return 'demo'
  if (p.attempts === 0) return 'new'
  return 'retry'
}

export function resume(p: Exercise) {
  return { path: '/problems/' + p.id, query: p.lastSubmissionId ? { from: p.lastSubmissionId } : {} }
}
