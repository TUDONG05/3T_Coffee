interface CredentialResponse {
  credential: string
}

export interface GoogleIdentity {
  accounts: {
    id: {
      initialize: (configuration: {
        client_id: string
        nonce: string
        callback: (response: CredentialResponse) => void
        auto_select: boolean
        ux_mode: 'popup'
      }) => void
      renderButton: (container: HTMLElement, options: {
        type: 'standard'
        theme: 'outline'
        size: 'large'
        text: 'signin_with'
        shape: 'rectangular'
        locale: string
        width: number
      }) => void
      cancel: () => void
      disableAutoSelect: () => void
    }
  }
}

declare global {
  interface Window { google?: GoogleIdentity }
}

let sdkPromise: Promise<GoogleIdentity> | null = null

export function loadGoogleIdentity(): Promise<GoogleIdentity> {
  if (window.google?.accounts.id) return Promise.resolve(window.google)
  if (sdkPromise) return sdkPromise
  sdkPromise = new Promise<GoogleIdentity>((resolve, reject) => {
    const script = document.createElement('script')
    script.src = 'https://accounts.google.com/gsi/client'
    script.async = true
    script.defer = true
    let settled = false
    const cleanup = () => {
      clearTimeout(timeout)
      script.removeEventListener('load', loaded)
      script.removeEventListener('error', failed)
    }
    const failed = () => {
      if (settled) return
      settled = true
      cleanup()
      script.remove()
      reject(new Error('Không tải được Google. Vui lòng kiểm tra kết nối hoặc trình chặn nội dung.'))
    }
    const loaded = () => {
      if (settled) return
      if (!window.google?.accounts.id) { failed(); return }
      settled = true
      cleanup()
      resolve(window.google)
    }
    const timeout = setTimeout(failed, 12000)
    script.addEventListener('load', loaded)
    script.addEventListener('error', failed)
    document.head.appendChild(script)
  }).catch((error: unknown) => {
    sdkPromise = null
    throw error
  })
  return sdkPromise
}
