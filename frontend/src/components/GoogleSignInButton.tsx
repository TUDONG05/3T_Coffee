import { useEffect, useRef, useState } from 'react'
import { Button, Divider } from 'antd'
import { useAuth } from '../context/AuthContext'
import { loadGoogleIdentity } from '../services/google'
import { getError } from './ui'

function GoogleMark() {
  return <svg width="18" height="18" viewBox="0 0 48 48" aria-hidden="true"><path fill="#4285F4" d="M43.6 24.5c0-1.5-.1-2.9-.4-4.3H24v8.1h11a9.4 9.4 0 0 1-4.1 6.2v5.1h6.6c3.9-3.6 6.1-8.9 6.1-15.1Z"/><path fill="#34A853" d="M24 44c5.5 0 10.1-1.8 13.5-4.9L30.9 34c-1.8 1.2-4.1 1.9-6.9 1.9-5.3 0-9.8-3.6-11.4-8.4H5.8v5.3A20.4 20.4 0 0 0 24 44Z"/><path fill="#FBBC05" d="M12.6 27.5a12.2 12.2 0 0 1 0-7V15.2H5.8a20 20 0 0 0 0 17.6Z"/><path fill="#EA4335" d="M24 12.1c3 0 5.6 1 7.7 3l5.8-5.8A19.4 19.4 0 0 0 24 4 20.4 20.4 0 0 0 5.8 15.2l6.8 5.3c1.6-4.8 6.1-8.4 11.4-8.4Z"/></svg>
}

export default function GoogleSignInButton({ disabled, onCredential }: {
  disabled: boolean
  onCredential: (credential: string) => Promise<boolean>
}) {
  const { api } = useAuth()
  const container = useRef<HTMLDivElement>(null)
  const latest = useRef({ disabled, onCredential })
  latest.current = { disabled, onCredential }
  const [attempt, setAttempt] = useState(0)
  const [state, setState] = useState<'loading' | 'ready' | 'disabled' | 'error'>('loading')
  const [issue, setIssue] = useState('')

  useEffect(() => {
    let active = true
    let received = false
    let resizeObserver: ResizeObserver | undefined
    setState('loading'); setIssue('')
    async function initialize() {
      try {
        const configuration = await api.request<{ enabled: boolean, clientId: string }>('/auth/google/config', { auth: false })
        if (!active) return
        if (!configuration.enabled) { setState('disabled'); return }
        const sdk = await loadGoogleIdentity()
        if (!active) return
        const challenge = await api.request<{ nonce: string }>('/auth/google/challenge', { method: 'POST', auth: false, body: {} })
        if (!active || !container.current) return
        sdk.accounts.id.initialize({
          client_id: configuration.clientId,
          nonce: challenge.nonce,
          auto_select: false,
          ux_mode: 'popup',
          callback: (response) => {
            if (!active || received || latest.current.disabled || !response.credential) return
            received = true
            void latest.current.onCredential(response.credential).then((success) => {
              if (active && !success) setAttempt((value) => value + 1)
            })
          },
        })
        const host = container.current
        const renderer = document.createElement('div')
        renderer.style.transformOrigin = 'top left'
        host.replaceChildren(renderer)
        let previousWidth = 0
        const fitButton = () => {
          if (!active) return
          const availableWidth = host.parentElement?.clientWidth ?? 0
          if (!availableWidth || availableWidth === previousWidth) return
          previousWidth = availableWidth
          // GIS supports up to 400px. Scale its real button to fill wider forms.
          const width = Math.min(400, availableWidth)
          const scale = availableWidth / width
          renderer.style.width = `${width}px`
          renderer.style.transform = `scale(${scale})`
          host.style.height = `${44 * scale}px`
          renderer.replaceChildren()
          sdk.accounts.id.renderButton(renderer, {
            type: 'standard', theme: 'outline', size: 'large', text: 'signin_with',
            shape: 'rectangular', locale: 'vi', width,
          })
        }
        fitButton()
        resizeObserver = new ResizeObserver(fitButton)
        if (host.parentElement) resizeObserver.observe(host.parentElement)
        setState('ready')
      } catch (error) {
        if (active) { setIssue(getError(error)); setState('error') }
      }
    }
    void initialize()
    return () => {
      active = false
      resizeObserver?.disconnect()
      window.google?.accounts.id.cancel()
      container.current?.replaceChildren()
    }
  }, [api, attempt])

  return <div className="google-sign-in">
    <Divider plain>hoặc</Divider>
    <div ref={container} className={`google-button-host${disabled ? ' is-disabled' : ''}`} hidden={state !== 'ready'} aria-busy={disabled} inert={disabled}/>
    {state !== 'ready' && <Button block disabled icon={<GoogleMark/>}>{state === 'loading' ? 'Đang tải Google…' : 'Đăng nhập bằng Google'}</Button>}
    {state === 'disabled' && <p className="google-status">Đăng nhập Google tạm thời chưa khả dụng.</p>}
    {state === 'error' && <div className="google-load-error"><p role="alert">{issue}</p><Button type="link" disabled={disabled} onClick={() => setAttempt((value) => value + 1)}>Thử lại</Button></div>}
  </div>
}
