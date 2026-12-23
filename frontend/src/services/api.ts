import type { Session } from '../types.ts'

export class ApiError extends Error {
  status: number
  retryAfterSeconds?: number

  constructor(message: string, status: number, retryAfterSeconds?: number) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.retryAfterSeconds = retryAfterSeconds
  }
}

interface RequestOptions {
  responseType?: 'json' | 'blob'
  idempotencyKey?: string
  method?: string
  body?: unknown
  auth?: boolean
  turnstileToken?: string
}

export function isSession(value: unknown): value is Session {
  if (!value || typeof value !== 'object') return false
  const candidate = value as Partial<Session>
  return typeof candidate.accessToken === 'string' && !!candidate.accessToken
    && typeof candidate.refreshToken === 'string' && !!candidate.refreshToken
    && typeof candidate.user?.id === 'number'
    && typeof candidate.user?.email === 'string'
    && typeof candidate.user?.fullName === 'string'
    && Array.isArray(candidate.user?.roles)
    && candidate.user.roles.every((role) => typeof role === 'string')
}

function errorMessage(status: number, detail: string, path: string) {
  if (path === '/orders' && (status === 400 || status === 409)) return detail || 'Thông tin đặt hàng đã thay đổi. Vui lòng kiểm tra lại giỏ hàng.'
  if (path === '/orders' && (status === 502 || status === 503)) return detail || 'Cổng thanh toán VietQR đang tạm gián đoạn. Vui lòng thử lại sau ít phút.'
  if (status === 409 && /^\/orders\/\d+\/cancel$/.test(path)) return detail || 'Đơn hàng không còn đủ điều kiện hủy. Vui lòng tải lại danh sách.'
  if ((path.startsWith('/payments/') || /^\/orders\/\d+\/(payment\/refresh|status|cancel)$/.test(path)) && detail && (status === 400 || status === 409 || status === 502 || status === 503)) return detail
  if (path.startsWith('/auth/google')) {
    if (status === 401) return 'Không thể xác minh đăng nhập Google. Vui lòng thử lại.'
    if (status === 403) return 'Tài khoản đang bị khóa. Vui lòng liên hệ quản trị viên.'
    if (status === 409) return 'Email này đã có tài khoản. Vui lòng đăng nhập bằng mật khẩu.'
    if (status === 503) return 'Đăng nhập Google tạm thời chưa khả dụng.'
  }
  if (status === 401) {
    if (path === '/auth/login') return 'Email hoặc mật khẩu chưa đúng. Vui lòng kiểm tra lại.'
    if (path === '/auth/reset-password') return 'Liên kết đã hết hạn hoặc đã được sử dụng. Vui lòng yêu cầu liên kết mới.'
    if (path === '/users/me/password') return 'Mật khẩu hiện tại chưa đúng.'
    return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.'
  }
  if (status === 403) return path === '/auth/login'
    ? 'Tài khoản đang bị khóa. Vui lòng liên hệ quản trị viên.'
    : 'Bạn không có quyền thực hiện thao tác này.'
  if (status === 409) return 'Email này đã được đăng ký. Hãy đăng nhập hoặc sử dụng email khác.'
  if (status === 429) return 'Bạn đã gửi quá nhiều yêu cầu. Vui lòng thử lại sau.'
  if (status >= 500) return 'Hệ thống đang tạm gián đoạn. Vui lòng thử lại sau ít phút.'
  if (status === 404) return 'Không tìm thấy thông tin yêu cầu. Vui lòng tải lại trang.'
  if (/Cannot lock your own account/.test(detail)) return 'Bạn không thể khóa tài khoản của chính mình.'
  if (/Cannot change your own role/.test(detail)) return 'Bạn không thể thay đổi quyền của chính mình.'
  if (/Password must/.test(detail)) return 'Mật khẩu cần 8–64 ký tự, có ít nhất một chữ cái và một chữ số.'
  if (/Delivery address must not exceed/.test(detail)) return 'Địa chỉ nhận hàng không được vượt quá 500 ký tự.'
  if (path === '/users/me') {
    if (detail === 'Full name must not be blank') return 'Vui lòng nhập họ và tên.'
    if (detail === 'Full name must not exceed 150 characters') return 'Họ và tên không được vượt quá 150 ký tự.'
    if (detail === 'Phone must not exceed 30 characters') return 'Số điện thoại không được vượt quá 30 ký tự.'
    if (detail === 'Phone must contain 9-15 digits and valid formatting') return 'Số điện thoại cần từ 9–15 chữ số và đúng định dạng.'
  }
  return 'Thông tin chưa hợp lệ. Vui lòng kiểm tra các trường và thử lại.'
}

export function createApiClient({ getSession, saveSession, getGeneration = () => 0, transport = fetch }: {
  getSession: () => Session | null
  saveSession: (value: Session | null) => void
  getGeneration?: () => number
  transport?: typeof fetch
}) {
  let refreshing: Promise<void> | null = null

  async function send(path: string, options: RequestOptions, token?: string) {
    const multipart = typeof FormData !== 'undefined' && options.body instanceof FormData
    const headers: Record<string, string> = { Accept: 'application/json' }
    if (options.body !== undefined && !multipart) headers['Content-Type'] = 'application/json'
    if (token) headers.Authorization = `Bearer ${token}`
    if (options.idempotencyKey) headers['Idempotency-Key'] = options.idempotencyKey
    if (options.turnstileToken) headers['X-Turnstile-Token'] = options.turnstileToken
    try {
      return await transport(`/api${path}`, {
        method: options.method ?? 'GET', headers,
        credentials: 'same-origin',
        body: multipart ? options.body as FormData : options.body === undefined ? undefined : JSON.stringify(options.body),
        signal: AbortSignal.timeout(path === '/chat/messages' ? 150000 : path.startsWith('/knowledge/') ? 120000 : 15000),
      })
    } catch {
      throw new ApiError('Không thể kết nối máy chủ. Vui lòng kiểm tra kết nối và thử lại.', 0)
    }
  }

  async function fail(response: Response, path: string): Promise<never> {
    const problem = await response.json().catch(() => ({})) as { detail?: string, title?: string, retryAfterSeconds?: number }
    if (path === '/chat/messages' && typeof problem.detail === 'string') {
      const retryHeader = Number(response.headers.get('Retry-After'))
      throw new ApiError(problem.detail, response.status, Number.isFinite(retryHeader) && retryHeader > 0 ? retryHeader : undefined)
    }
    if (path.startsWith('/knowledge/') && response.status !== 401 && response.status !== 403 && typeof problem.detail === 'string') {
      throw new ApiError(problem.detail, response.status)
    }
    if (path === '/users/me/avatar' && response.status === 400 && typeof problem.detail === 'string') {
      throw new ApiError(problem.detail, 400)
    }
    if ((path === '/reviews' || path.startsWith('/reviews/')) && [403, 503].includes(response.status) && typeof problem.detail === 'string') {
      throw new ApiError(problem.detail, response.status)
    }
    if (path.startsWith('/cart') && typeof problem.detail === 'string' && response.status !== 401) {
      throw new ApiError(problem.detail, response.status)
    }
    if (['Turnstile verification failed', 'Registration verification failed', 'Password reset verification failed'].includes(problem.title ?? '') && typeof problem.detail === 'string') {
      const retry = typeof problem.retryAfterSeconds === 'number' && Number.isFinite(problem.retryAfterSeconds) ? Math.max(0, problem.retryAfterSeconds) : undefined
      throw new ApiError(problem.detail, response.status, retry)
    }
    throw new ApiError(errorMessage(response.status, problem.detail ?? '', path), response.status)
  }

  async function refresh() {
    const before = getSession()
    const generation = getGeneration()
    if (!before) throw new ApiError('Vui lòng đăng nhập lại để tiếp tục.', 401)
    const response = await send('/auth/refresh', { method: 'POST', body: { refreshToken: before.refreshToken } })
    if (!response.ok) {
      if ([401, 403].includes(response.status) && getGeneration() === generation && getSession()?.refreshToken === before.refreshToken) saveSession(null)
      return fail(response, '/auth/refresh')
    }
    const next: unknown = await response.json()
    if (getGeneration() !== generation || getSession()?.refreshToken !== before.refreshToken) throw new ApiError('Phiên đăng nhập đã thay đổi. Vui lòng thử lại.', 401)
    if (!isSession(next)) throw new ApiError('Máy chủ trả về phiên đăng nhập không hợp lệ.', 502)
    const latestUser = getSession()?.user
    saveSession(latestUser && latestUser !== before.user
      ? { ...next, user: { ...next.user, fullName: latestUser.fullName, phone: latestUser.phone, deliveryAddress: latestUser.deliveryAddress } }
      : next)
  }

  async function request<T = void>(path: string, options: RequestOptions = {}): Promise<T> {
    const auth = options.auth !== false
    const before = getSession()
    const generation = getGeneration()
    const verifySession = () => {
      if (auth && (getGeneration() !== generation || getSession()?.user.id !== before?.user.id)) {
        throw new ApiError('Phiên đăng nhập đã thay đổi. Vui lòng thử lại.', 401)
      }
    }
    const wrongCurrentPassword = async (response: Response) => {
      if (path !== '/users/me/password' || response.status !== 401) return false
      const problem = await response.clone().json().catch(() => ({})) as { detail?: string }
      return problem.detail === 'Current password is incorrect'
    }
    const token = auth ? before?.accessToken : undefined
    let response = await send(path, options, token)
    verifySession()
    if (await wrongCurrentPassword(response)) return fail(response, path)
    if (auth && response.status === 401 && getSession()) {
      if (getSession()?.accessToken === token) {
        refreshing ??= refresh().finally(() => { refreshing = null })
        await refreshing
      }
      verifySession()
      const nextToken = getSession()?.accessToken
      if (!nextToken) throw new ApiError('Vui lòng đăng nhập lại để tiếp tục.', 401)
      response = await send(path, options, nextToken)
      verifySession()
      if (await wrongCurrentPassword(response)) return fail(response, path)
      if (response.status === 401 && getSession()?.accessToken === nextToken) saveSession(null)
    }
    if (!response.ok) return fail(response, path)
    if (response.status === 204) return undefined as T
    const result = (options.responseType === 'blob' ? await response.blob() : await response.json()) as T
    verifySession()
    return result
  }

  return { request }
}
