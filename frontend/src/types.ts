export interface User {
  id: number
  username: string
  role: 'TEACHER' | 'STUDENT'
}

export interface Page<T> {
  items: T[]
  total: number
  page: number
  pageSize: number
}

export interface ProblemInput {
  title: string
  description: string
  inputSpec: string
  outputSpec: string
  difficulty: string
  timeLimitMs: number
  memoryMb: number
}
export interface Problem extends ProblemInput {
  id: number
  status: 'DRAFT' | 'PUBLISHED' | 'OFFLINE'
  revision: number
}
export interface CaseInput {
  kind: 'NORMAL' | 'BOUNDARY'
  visible: boolean
  feature: string | null
  inputData: string
  expectedOutput: string
}
export interface TestCase extends CaseInput { id: number }
export interface Trial extends Omit<CaseInput, 'inputData' | 'expectedOutput'> {
  caseId: number
  verdict: string
  inputData?: string
  expectedOutput?: string
  actualOutput?: string | null
  elapsedMs?: number | null
  memoryKb?: number | null
}

export interface Modes {
  judgeMode: 'MOCK' | 'DOCKER'
  llmMode: 'MOCK' | 'ONLINE'
}
export interface Options extends Modes {
  examples: { kind: string, sourceCode: string }[]
}
export interface Ticket { evaluationId: number, submissionId: number }
export interface HistoryRow extends Modes {
  ruleVersion?: string
  revision: number
  problemTitle: string
  studentName: string
  id: number
  submissionId?: number
  evaluationId?: number
  problemId: number
  studentId: number
  createdAt: string
  status: string
  verdict: string | null
  totalScore: number | null
  scoreValid: boolean
}
export interface Submission {
  id: number
  problem: Problem
  sourceCode: string
  studentId: number
  createdAt: string
  snapshot: TestCase[] | { problem: Problem & { referenceCode: string }, cases: TestCase[] }
}
export interface Judge { compileLog: string, environment: string }
export type DimensionName = 'correctness' | 'boundary' | 'logic' | 'quality'
export interface Dimension {
  dimension: DimensionName
  score: number | null
  maximum: number
  basis: string
}
export interface Diagnosis {
  category: string
  subtype: string
  source: string
  location: { startLine: number, endLine: number } | null
  reason: string
  evidence: string[]
  caseIds: number[]
  suggestion: string
  confidence: number | null
  verificationStatus: 'CONFIRMED' | 'POTENTIAL'
}
export interface Report extends Ticket, Modes {
  status: string
  verdict?: string
  createdAt: string
  judgeId: number | null
  failure: string | null
  scoreValid: boolean
  totalScore: number | null
  testSummary?: { normalPassed: number, normalTotal: number, boundaryPassed: number, boundaryTotal: number }
  primaryError: Diagnosis | null
  secondaryErrors: Diagnosis[]
  feedback: { summary: string, strengths: string[], improvements: string[] } | null
  strategy: string
  ruleVersion: string
  promptVersion: string
}
export interface Standards {
  version: string
  weights: Record<DimensionName, number>
  metrics: Record<string, { dimension: DimensionName, title: string, max: number }>
  correctness: string
  boundary: string
  compileFailure: string
}
export interface Dictionary {
  version: string
  categories: Record<string, { name: string, subtypes: Record<string, string> }>
}

export interface Exercise extends Pick<Problem, 'id' | 'title' | 'difficulty' | 'description' | 'timeLimitMs' | 'memoryMb' | 'revision'> {
  alias?: string | null
  bookmarked: boolean
  attempts: number
  passed: boolean
  simulatedPass: boolean
  bestScore: number | null
  bestEvaluationId: number | null
  simulatedScore: boolean
  lastSubmissionId: number | null
  lastEvaluationId: number | null
  lastSubmittedAt: string | null
  lastStatus: string | null
  lastVerdict: string | null
  inProgress: boolean
}
