import { parse, stringify } from 'lossless-json'

const API_ROOT = '/api/v1/'

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly retryAfter: string | null

  constructor(status: number, code: string, retryAfter: string | null = null) {
    super(code)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.retryAfter = retryAfter
  }
}

type Method = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
type Request<T> = {
  path: `/${string}`
  method?: Method
  body?: unknown
  decode: (data: unknown) => T
  signal?: AbortSignal
  timeoutMs?: number
  auth?: 'bearer' | 'browser'
  browserBearer?: string
  csrf?: string
  idempotencyKey?: string
  recover?: boolean
  download?: 'csv'
}

type SessionHooks = {
  accessToken: () => string | null
  generation: () => number
  signal: () => AbortSignal
  recover: (failedToken: string | null) => Promise<boolean>
  forbidden: () => void
}

const statusCode: Record<number, string> = {
  400: 'invalid-request', 401: 'unauthorized', 403: 'forbidden', 404: 'missing',
  409: 'conflict', 413: 'too-large', 422: 'business-rule', 429: 'rate-limited', 503: 'unavailable',
}

export function createApiClient(hooks: SessionHooks, send: typeof fetch = fetch) {
  return async function request<T>(input: Request<T>): Promise<T> {
    const url = new URL(API_ROOT + input.path.slice(1), 'https://stockflow.invalid')
    if (url.origin !== 'https://stockflow.invalid' || !url.pathname.startsWith(API_ROOT) ||
        /[\\#]/.test(input.path) || /%(?:2f|5c)/i.test(url.pathname)) {
      throw new ApiError(0, 'invalid-api-path')
    }
    const method = input.method ?? 'GET'
    const browserAuth = input.auth === 'browser'
    if (browserAuth !== url.pathname.startsWith(API_ROOT + 'auth/browser/')) {
      throw new ApiError(0, 'invalid-auth-transport')
    }
    const generation = hooks.generation()
    const userSignal = hooks.signal()
    const headers = new Headers({ Accept: input.download ? 'text/csv' : 'application/json' })
    if (input.body !== undefined) headers.set('Content-Type', 'application/json')
    if (input.csrf) headers.set('X-StockFlow-CSRF', input.csrf)
    if (input.idempotencyKey) headers.set('Idempotency-Key', input.idempotencyKey)
    const body = input.body === undefined ? undefined : stringify(input.body)
    const timeout = AbortSignal.timeout(input.timeoutMs ?? 15000)
    const signal = AbortSignal.any([
      timeout, ...(input.signal ? [input.signal] : []), ...(!browserAuth ? [userSignal] : []),
    ])

    async function attempt(canRecover: boolean): Promise<T> {
      if (!browserAuth && generation !== hooks.generation()) throw new ApiError(0, 'session-changed')
      const token = browserAuth ? input.browserBearer ?? null : hooks.accessToken()
      if (token) headers.set('Authorization', `Bearer ${token}`)
      else headers.delete('Authorization')

      let response: Response
      let text: string
      let download: Blob | undefined
      try {
        response = await send(url.pathname + url.search, {
          method, body, headers, signal, redirect: 'error',
          cache: 'no-store', credentials: browserAuth ? 'same-origin' : 'omit',
        })
        if (input.download && response.ok) {
          if (!/^text\/csv(?:;|$)/i.test(response.headers.get('Content-Type') ?? '')) throw new Error('Invalid download')
          download = await response.blob()
          text = ''
        } else text = await response.text()
      } catch {
        if (timeout.aborted) throw new ApiError(0, 'timeout')
        if (signal.aborted) throw new ApiError(0, 'cancelled')
        throw new ApiError(0, 'network')
      }
      if (!browserAuth && generation !== hooks.generation()) throw new ApiError(0, 'session-changed')
      if (response.status === 401 && canRecover && await hooks.recover(token)) {
        signal.throwIfAborted()
        return attempt(false)
      }
      if (!browserAuth && response.status === 403 && input.recover !== false) hooks.forbidden()
      if (!response.ok) {
        throw new ApiError(response.status, statusCode[response.status] ?? 'request-failed',
          response.headers.get('Retry-After'))
      }
      try {
        if (input.download) {
          if (!download || download.size > 5 * 1024 * 1024) throw new Error('Invalid download')
          return input.decode(download)
        }
        if (response.status === 204) return input.decode(undefined)
        const envelope = parse(text) as { success?: unknown; data?: unknown } | null
        if (envelope?.success !== true || !Object.hasOwn(envelope, 'data')) throw new Error()
        return input.decode(envelope.data)
      } catch {
        throw new ApiError(0, 'invalid-response')
      }
    }

    // The caller owns all write retries and must reuse the original payload and key when the API permits replay.
    return attempt(!browserAuth && method === 'GET' && input.recover !== false)
  }
}
