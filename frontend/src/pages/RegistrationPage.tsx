import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Button, Modal, Tabs } from 'antd'
import GoogleSignInButton from '../components/GoogleSignInButton'
import TurnstileChallenge from '../components/TurnstileChallenge'
import { Field, Notice, SubmitButton, getError } from '../components/ui'
import { navigate } from '../components/navigation'
import { useAuth } from '../context/AuthContext'
import { isSession } from '../services/api'
import './registration.css'

interface PendingRegistration {
  registrationId: string
  email: string
  expiresIn: number
  retryAfter: number
}

function readPending(value: unknown): PendingRegistration {
  const data = value as Partial<PendingRegistration> | null
  if (!data || typeof data.registrationId !== 'string' || !data.registrationId
    || typeof data.email !== 'string' || !data.email
    || typeof data.expiresIn !== 'number' || !Number.isFinite(data.expiresIn) || data.expiresIn <= 0
    || typeof data.retryAfter !== 'number' || !Number.isFinite(data.retryAfter) || data.retryAfter < 0) {
    throw new Error('Không thể đọc thông tin xác thực từ máy chủ. Vui lòng thử lại.')
  }
  return data as PendingRegistration
}

export default function RegistrationPage() {
  const { api, saveSession, getGeneration } = useAuth()
  const active = useRef(true)
  const busy = useRef(false)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [registration, setRegistration] = useState<PendingRegistration | null>(null)
  const [otp, setOtp] = useState('')
  const [expiresAt, setExpiresAt] = useState(0)
  const [resendAt, setResendAt] = useState(0)
  const [now, setNow] = useState(Date.now)
  const [turnstileToken, setTurnstileToken] = useState<string | null>(null)
  const [challengeVersion, setChallengeVersion] = useState(0)

  useEffect(() => { active.current = true; return () => { active.current = false } }, [])
  useEffect(() => {
    if (!registration) return
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [registration])

  const secondsLeft = Math.max(0, Math.ceil((expiresAt - now) / 1000))
  const resendWait = Math.max(0, Math.ceil((resendAt - now) / 1000))

  function showChallenge(data: PendingRegistration) {
    const timestamp = Date.now()
    setRegistration(data)
    setEmail(data.email)
    setOtp('')
    setNow(timestamp)
    setExpiresAt(timestamp + data.expiresIn * 1000)
    setResendAt(timestamp + data.retryAfter * 1000)
  }

  function acceptSession(response: unknown, generation: number) {
    if (!active.current || generation !== getGeneration()) return false
    if (!isSession(response)) throw new Error('Không thể đọc thông tin đăng nhập từ máy chủ. Vui lòng thử lại.')
    saveSession(response)
    const next = new URLSearchParams(location.search).get('next')
    navigate(next && ['/account', '/account/password', '/admin/customers'].includes(next) ? next : '/account', true)
    return true
  }

  async function perform(task: (generation: number, token: string) => Promise<boolean>): Promise<boolean> {
    if (busy.current || !active.current) return false
    if (turnstileToken === null) { setError('Vui lòng hoàn tất xác minh bảo mật.'); return false }
    busy.current = true
    setPending(true)
    setError('')
    setMessage('')
    const generation = getGeneration()
    try {
      return await task(generation, turnstileToken)
    } catch (failure) {
      if (active.current && generation === getGeneration()) {
        setError(getError(failure))
        const retryAfter = (failure as { retryAfterSeconds?: unknown } | null)?.retryAfterSeconds
        if (typeof retryAfter === 'number' && Number.isFinite(retryAfter) && retryAfter > 0) {
          setNow(Date.now())
          setResendAt(Date.now() + retryAfter * 1000)
        }
      }
      return false
    } finally {
      busy.current = false
      if (active.current) {
        setPending(false)
        setTurnstileToken(null)
        setChallengeVersion((value) => value + 1)
      }
    }
  }

  function start(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const password = String(form.get('password') ?? '')
    if (password !== form.get('confirmation')) { setError('Mật khẩu xác nhận chưa khớp. Vui lòng nhập lại.'); return }
    void perform(async (generation, token) => {
      const result = await api.request<unknown>('/auth/register', {
        method: 'POST', auth: false, turnstileToken: token,
        body: { fullName: fullName.trim(), email: email.trim(), password },
      })
      if (!active.current || generation !== getGeneration()) return false
      // Moving to the OTP form unmounts both password fields; no password is retained.
      showChallenge(readPending(result))
      return true
    })
  }

  function verify(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!registration || secondsLeft === 0) return
    void perform(async (generation, token) => {
      const result = await api.request<unknown>('/auth/register/verify', {
        method: 'POST', auth: false, turnstileToken: token,
        body: { registrationId: registration.registrationId, otp },
      })
      return acceptSession(result, generation)
    })
  }

  function resend() {
    if (!registration || resendWait > 0) return
    void perform(async (generation, token) => {
      const result = await api.request<unknown>('/auth/register/resend', {
        method: 'POST', auth: false, turnstileToken: token,
        body: { registrationId: registration.registrationId },
      })
      if (!active.current || generation !== getGeneration()) return false
      showChallenge(readPending(result))
      setMessage('Mã mới đã được gửi. Vui lòng dùng mã trong email mới nhất.')
      return true
    })
  }

  function editEmail() {
    if (busy.current) return
    setRegistration(null)
    setOtp('')
    setError('')
    setMessage('')
    setTurnstileToken(null)
    setChallengeVersion((value) => value + 1)
  }

  return <Modal open centered width={480} footer={null} className="auth-dialog registration-dialog"
    title={<h1 id="page-title" className="sr-only" tabIndex={-1}>Đăng ký tài khoản</h1>}
    onCancel={() => { if (!busy.current) navigate('/') }} closable={!pending} keyboard={!pending} mask={{ closable: !pending }} destroyOnHidden>
    <section className="auth-layout" aria-label="Đăng ký tài khoản"><section className="auth-form-panel registration-panel"><div className="auth-form-inner">
      <Tabs className="account-auth-tabs" activeKey="register" onChange={(key) => { if (!busy.current) navigate(`/${key}`) }} items={[{ key: 'login', label: 'Đăng nhập', disabled: pending }, { key: 'register', label: 'Đăng ký' }]}/>
      <ol className="registration-steps" aria-label="Các bước đăng ký">
        <li className={!registration ? 'current' : 'complete'} aria-current={!registration ? 'step' : undefined}><span aria-hidden="true">1</span>Thông tin tài khoản</li>
        <li className={registration ? 'current' : ''} aria-current={registration ? 'step' : undefined}><span aria-hidden="true">2</span>Xác thực email</li>
      </ol>
      {error && <Notice>{error}</Notice>}
      {message && <Notice kind="success">{message}</Notice>}
      {!registration ? <>
        <form key="details" onSubmit={start}><fieldset disabled={pending}>
          <Field name="fullName" label="Họ và tên" placeholder="Nguyễn Minh Anh" autoComplete="name" required maxLength={150} value={fullName} onChange={(event) => setFullName(event.target.value)}/>
          <Field name="email" label="Địa chỉ email" type="email" placeholder="ban@example.com" autoComplete="email" required maxLength={254} value={email} onChange={(event) => setEmail(event.target.value)}/>
          <Field name="password" label="Mật khẩu" type="password" placeholder="Tạo mật khẩu" autoComplete="new-password" required minLength={8} maxLength={64} pattern="(?=.*[A-Za-z])(?=.*[0-9]).{8,64}" title="8–64 ký tự, có ít nhất một chữ cái và một chữ số"/>
          <Field name="confirmation" label="Xác nhận mật khẩu" type="password" placeholder="Nhập lại mật khẩu" autoComplete="new-password" required maxLength={64}/>
          <TurnstileChallenge onToken={setTurnstileToken} resetKey={challengeVersion}/>
          <SubmitButton pending={pending} disabled={turnstileToken === null}>Gửi mã xác thực</SubmitButton>
        </fieldset></form>
        <GoogleSignInButton disabled={pending || turnstileToken === null} onCredential={(credential) => perform(async (generation, token) => {
          const result = await api.request<unknown>('/auth/google', { method: 'POST', auth: false, body: { credential }, turnstileToken: token })
          return acceptSession(result, generation)
        })}/>
      </> : <>
        <div className="registration-email"><h2>Kiểm tra email của bạn</h2><p>Nhập mã 6 chữ số đã gửi đến <strong>{registration.email}</strong>.</p></div>
        <form key="verification" onSubmit={verify}><fieldset disabled={pending}>
          <Field name="otp" label="Mã xác thực" placeholder="Nhập mã 6 chữ số" autoComplete="one-time-code" inputMode="numeric" required pattern="[0-9]{6}" minLength={6} maxLength={6} value={otp} onChange={(event) => setOtp(event.target.value.replace(/[^0-9]/g, '').slice(0, 6))}/>
          <p className={`registration-expiry${secondsLeft === 0 ? ' expired' : ''}`}>{secondsLeft > 0 ? `Mã còn hiệu lực ${Math.floor(secondsLeft / 60)}:${String(secondsLeft % 60).padStart(2, '0')}` : 'Mã đã hết hạn. Vui lòng yêu cầu mã mới.'}</p>
          <TurnstileChallenge onToken={setTurnstileToken} resetKey={challengeVersion}/>
          <SubmitButton pending={pending} disabled={turnstileToken === null || otp.length !== 6 || secondsLeft === 0}>Xác thực và tạo tài khoản</SubmitButton>
        </fieldset></form>
        <div className="registration-secondary-actions"><Button type="link" disabled={pending || resendWait > 0 || turnstileToken === null} onClick={resend}>{resendWait > 0 ? `Gửi lại sau ${resendWait}s` : 'Gửi lại mã'}</Button><Button type="text" disabled={pending} onClick={editEmail}>Đổi email</Button></div>
      </>}
    </div></section></section>
  </Modal>
}
