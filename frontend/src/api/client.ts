export const TOKEN_KEY = 'od.token'

/** Error carrying a parsed RFC 7807 ProblemDetails response. */
export class ApiError extends Error {
  readonly status: number
  readonly fieldErrors: Record<string, string>

  constructor(status: number, title: string, fieldErrors: Record<string, string> = {}) {
    super(title)
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

let onUnauthorized: (() => void) | null = null

/** Registered by AuthContext: called when an authenticated request gets 401 (expired/revoked token). */
export function setUnauthorizedHandler(handler: (() => void) | null) {
  onUnauthorized = handler
}

const DEFAULT_MESSAGES: Record<number, string> = {
  401: 'Your session has expired. Please log in again.',
  403: "You don't have permission to do that.",
  404: 'Not found.',
  429: 'Too many attempts. Please wait a minute and try again.',
}

/** Lower-camel field names so server errors ("Title", "ResolutionNotes") map onto form fields. */
const fieldKey = (key: string) => key.replace(/^\$\./, '').replace(/^./, (c) => c.toLowerCase())

async function request(path: string, init: RequestInit = {}): Promise<Response> {
  const token = localStorage.getItem(TOKEN_KEY)
  const headers = new Headers(init.headers)
  if (token) headers.set('Authorization', `Bearer ${token}`)
  if (init.body && !headers.has('Content-Type')) headers.set('Content-Type', 'application/json')

  let res: Response
  try {
    res = await fetch(`/api${path}`, { ...init, headers })
  } catch {
    throw new ApiError(0, "Can't reach the server. Check your connection and try again.")
  }
  if (res.ok) return res

  if (res.status === 401 && token) onUnauthorized?.()

  let title = DEFAULT_MESSAGES[res.status] ?? 'Something went wrong. Please try again.'
  const fieldErrors: Record<string, string> = {}
  try {
    const problem = await res.json()
    if (problem.errors) {
      for (const [key, messages] of Object.entries(problem.errors as Record<string, string[]>))
        fieldErrors[fieldKey(key)] = messages[0]
      title = 'Please fix the highlighted fields.'
    } else if (problem.title && res.status !== 401) {
      title = problem.title
    }
  } catch {
    /* non-JSON error body */
  }
  if (res.status === 401 && !token && !Object.keys(fieldErrors).length) title = 'Invalid email or password.'
  throw new ApiError(res.status, title, fieldErrors)
}

export async function api<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await request(path, init)
  return (res.status === 204 ? undefined : await res.json()) as T
}

export const apiSend = <T>(method: 'POST' | 'PUT' | 'DELETE', path: string, body?: unknown) =>
  api<T>(path, { method, body: body === undefined ? undefined : JSON.stringify(body) })

/** Downloads a file response (reports) through a temporary object URL. */
export async function download(path: string, fallbackName: string) {
  const res = await request(path)
  const disposition = res.headers.get('Content-Disposition') ?? ''
  const name = /filename\*=UTF-8''([^;]+)/.exec(disposition)?.[1] ?? /filename="?([^";]+)/.exec(disposition)?.[1]
  const url = URL.createObjectURL(await res.blob())
  const a = document.createElement('a')
  a.href = url
  a.download = name ? decodeURIComponent(name) : fallbackName
  a.click()
  URL.revokeObjectURL(url)
}

export const query = (params: Record<string, string | number | null | undefined>) => {
  const qs = new URLSearchParams()
  for (const [k, v] of Object.entries(params)) if (v !== null && v !== undefined && v !== '') qs.set(k, String(v))
  const s = qs.toString()
  return s ? `?${s}` : ''
}
