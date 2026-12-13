// A bounded longest common subsequence keeps inserted lines from shifting the entire file.
// Normalize platform line endings only; indentation and a final newline still matter.
export interface DiffLine {
  previous?: number
  current?: number
  text: string
}
export function sourceDiff(previous: string, current: string): DiffLine[] | null {
  const a = previous.split(/\r\n?|\n/)
  const b = current.split(/\r\n?|\n/)
  // Bound both DOM size and quadratic work on submissions with many short lines.
  if (a.length + b.length > 2000) return null
  const lcs = Array.from({ length: a.length + 1 }, () => new Uint16Array(b.length + 1))
  for (let i = a.length - 1; i >= 0; i--) {
    for (let j = b.length - 1; j >= 0; j--) {
      lcs[i][j] = a[i] === b[j] ? 1 + lcs[i + 1][j + 1] : Math.max(lcs[i + 1][j], lcs[i][j + 1])
    }
  }
  const lines: DiffLine[] = []
  let i = 0, j = 0
  while (i < a.length || j < b.length) {
    if (i < a.length && j < b.length && a[i] === b[j]) {
      lines.push({ text: a[i], previous: ++i, current: ++j })
    } else if (j === b.length || (i < a.length && lcs[i + 1][j] >= lcs[i][j + 1])) {
      lines.push({ text: a[i], previous: ++i })
    } else {
      lines.push({ text: b[j], current: ++j })
    }
  }
  return lines
}
