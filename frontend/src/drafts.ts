// Keep unsubmitted source in this tab only. A retry from history is its own draft.
export function draftPrefix(userId: number) {
  return 'codelens:draft:' + userId + ':'
}

export function clearDrafts(userId: number) {
  try {
    const prefix = draftPrefix(userId)
    for (const key of Object.keys(sessionStorage)) {
      if (key.startsWith(prefix)) sessionStorage.removeItem(key)
    }
  } catch { /* Blocked browser storage must not prevent logout. */ }
}
