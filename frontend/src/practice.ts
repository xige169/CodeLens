import type { Exercise, User } from './types'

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

// Only the current tab and login can reuse the last list's order. Keep code and
// submission IDs out of this snapshot: switching problems opens the default draft.
export interface PracticeFilters {
  tab:string
  keyword:string
  difficulty:string
  sort:string
  page:number
}
let trail: { owner:User, ids:number[], filters:PracticeFilters } | undefined

export function rememberTrail(owner:User, rows:Exercise[], filters:PracticeFilters) {
  trail = { owner, ids:rows.map(p => p.id), filters }
}

export function currentTrail(owner:User | undefined) {
  return owner && owner === trail?.owner ? trail : undefined
}
