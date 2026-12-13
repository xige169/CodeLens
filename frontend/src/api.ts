import { computed, ref, shallowRef, watch } from 'vue'
import { clearDrafts } from './drafts'
import type { User } from './types'

export const user = shallowRef<User>()
export const teacher = computed(() => user.value?.role === 'TEACHER')
export const sessionMessage = ref('')
let csrf: string | undefined

function clearSession(message = '') {
  csrf = undefined
  user.value = undefined
  sessionMessage.value = message
}

export class ApiError extends Error {
  constructor(public status: number, message: string) { super(message) }
}

const errors: Record<number, string> = {
  400: '请检查输入的字段和取值范围', 401: '请登录后继续', 403: '当前账号或会话无法执行此操作，请刷新页面',
  404: '记录不存在或当前账号无权查看', 409: '记录已存在',
}

export async function request<T>(path: string, method = 'GET', data?: unknown, signal?: AbortSignal): Promise<T> {
  const headers = new Headers()
  if (data !== undefined) headers.set('Content-Type', 'application/json')
  if (method !== 'GET') {
    csrf ??= (await request<{ token: string }>('/auth/csrf')).token
    headers.set('X-CSRF-TOKEN', csrf)
  }
  let response: Response
  try {
    response = await fetch('/api/v1' + path, {
      method, headers, credentials: 'same-origin', body: JSON.stringify(data), signal,
    })
  } catch {
    throw new Error('无法连接评测服务，请检查网络和后端服务')
  }
  const text = await response.text()
  const result = text && response.headers.get('content-type')?.includes('json') ? JSON.parse(text) : undefined
  if (!response.ok) {
    if (response.status === 401 && user.value) clearSession('登录已过期，请重新登录')
    if (response.status === 403 && method !== 'GET') {
      csrf = undefined
      if (user.value) clearSession('会话已变更，请重新登录')
    }
    throw new ApiError(response.status, result?.detail || errors[response.status] || '评测服务异常，请稍后重试')
  }
  if (method === 'GET' && result === undefined) throw new Error('接口响应异常，请检查后端地址')
  return result
}

export async function restore() {
  try {
    user.value = await request<User>('/auth/me')
  } catch (e) {
    if (!(e instanceof ApiError && e.status === 401)) sessionMessage.value = message(e)
  }
}

export async function login(username: string, password: string, register: boolean) {
  const credentials = { username: username.trim(), password }
  if (register) await request('/auth/register', 'POST', credentials)
  user.value = await request<User>('/auth/login', 'POST', credentials)
  csrf = undefined
  sessionMessage.value = ''
}

export async function logout() {
  const owner = user.value
  await request('/auth/logout', 'POST')
  if (owner) clearDrafts(owner.id)
  clearSession()
}

export function message(e: unknown) {
  return e instanceof Error ? e.message : '操作未完成，请重试'
}

export function query(fields: Record<string, string | number | undefined>) {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(fields)) {
    if (value !== undefined && value !== '') params.set(key, String(value))
  }
  return '?' + params
}

// Loading a different page cancels stale requests, including status polling.
export function useLoad<T>(load: (signal: AbortSignal) => Promise<T>) {
  const data = shallowRef<T>()
  const error = ref('')
  const attempt = ref(0)
  const retry = () => attempt.value++
  watch(attempt, async (_, __, onCleanup) => {
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    const signal = controller.signal
    error.value = ''
    data.value = undefined
    try {
      const value = await load(signal)
      if (!signal.aborted) data.value = value
    } catch (e) {
      if (!signal.aborted) error.value = message(e)
    }
  }, { immediate: true })
  return { data, error, retry }
}
