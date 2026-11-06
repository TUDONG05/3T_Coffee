import { useEffect, useRef, useState } from 'react'
import { Button, Spin } from 'antd'
import { useAuth } from '../context/AuthContext'
import { loadTurnstile } from '../services/turnstile'
import type { TurnstileSdk } from '../services/turnstile'
import { getError } from './ui'
import './turnstile.css'

// null: waiting/failed/expired; empty string: protection explicitly disabled.
export default function TurnstileChallenge({ onToken, resetKey }: {
  onToken: (token: string | null) => void
  resetKey: number
}) {
  const { api } = useAuth()
  const host = useRef<HTMLDivElement>(null)
  const [attempt, setAttempt] = useState(0)
  const [status, setStatus] = useState<'loading' | 'ready' | 'disabled' | 'error'>('loading')
  const [issue, setIssue] = useState('')
  const [compact, setCompact] = useState(() => typeof window !== 'undefined' && (window.matchMedia?.('(max-width:480px)').matches ?? false))

  useEffect(() => {
    const media = window.matchMedia('(max-width:480px)')
    const update = () => setCompact(media.matches)
    media.addEventListener('change', update)
    return () => media.removeEventListener('change', update)
  }, [])

  useEffect(() => {
    let active = true
    let widgetId: string | undefined
    let sdk: TurnstileSdk | undefined
    onToken(null)
    setStatus('loading')
    setIssue('')
    async function initialize() {
      try {
        const config = await api.request<{ enabled: boolean, siteKey: string }>('/auth/turnstile/config', { auth: false })
        if (!active) return
        if (config.enabled === false) { setStatus('disabled'); onToken(''); return }
        if (config.enabled !== true || !config.siteKey?.trim()) throw new Error('Chưa thể xác minh yêu cầu. Vui lòng thử lại sau.')
        sdk = await loadTurnstile()
        if (!active || !host.current) return
        const invalidate = (message: string) => {
          if (!active) return
          onToken(null)
          setIssue(message)
          setStatus('error')
        }
        widgetId = sdk.render(host.current, {
          sitekey: config.siteKey,
          action: 'auth', theme: 'light', size: compact ? 'compact' : 'flexible', language: 'vi', 'response-field': false,
          callback: (token) => { if (active) { onToken(token); setIssue(''); setStatus('ready') } },
          'expired-callback': () => invalidate('Xác minh đã hết hạn. Vui lòng xác minh lại.'),
          'error-callback': () => invalidate('Xác minh chưa thành công. Vui lòng thử lại.'),
          'timeout-callback': () => invalidate('Quá thời gian xác minh. Vui lòng thử lại.'),
        })
        if (active) setStatus((current) => current === 'loading' ? 'ready' : current)
      } catch (error) {
        if (active) { onToken(null); setIssue(getError(error)); setStatus('error') }
      }
    }
    void initialize()
    return () => {
      active = false
      if (widgetId !== undefined) sdk?.remove(widgetId)
    }
  }, [api, onToken, resetKey, attempt, compact])

  if (status === 'disabled') return null
  return <div className="turnstile-challenge">
    <div ref={host} className="turnstile-widget" aria-label="Xác minh bảo mật Cloudflare"/>
    {status === 'loading' && <div className="turnstile-loading" role="status"><Spin size="small"/>Đang tải xác minh…</div>}
    {issue && <div className="turnstile-error"><p role="alert">{issue}</p><Button type="link" htmlType="button" onClick={() => setAttempt((value) => value + 1)}>Xác minh lại</Button></div>}
  </div>
}
