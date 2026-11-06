export interface TurnstileOptions {
  sitekey: string
  action: string
  theme: 'light'
  size: 'flexible' | 'compact'
  language: 'vi'
  'response-field': false
  callback: (token: string) => void
  'expired-callback': () => void
  'error-callback': () => void
  'timeout-callback': () => void
}

export interface TurnstileSdk {
  render: (container: HTMLElement, options: TurnstileOptions) => string
  remove: (widgetId: string) => void
}

declare global {
  interface Window { turnstile?: TurnstileSdk }
}

let pending: Promise<TurnstileSdk> | undefined

export function loadTurnstile(): Promise<TurnstileSdk> {
  if (window.turnstile) return Promise.resolve(window.turnstile)
  if (pending) return pending
  pending = new Promise<TurnstileSdk>((resolve, reject) => {
    const script = document.createElement('script')
    script.src = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit'
    script.async = true
    script.defer = true
    const finish = () => { clearTimeout(timer); script.onload = null; script.onerror = null }
    const fail = () => {
      finish()
      script.remove()
      reject(new Error('Không thể tải bước xác minh. Vui lòng kiểm tra kết nối và thử lại.'))
    }
    const timer = setTimeout(fail, 20000)
    script.onload = () => {
      if (!window.turnstile) { fail(); return }
      finish()
      resolve(window.turnstile)
    }
    script.onerror = fail
    document.head.appendChild(script)
  }).catch((error: unknown) => { pending = undefined; throw error })
  return pending
}
