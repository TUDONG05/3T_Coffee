import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Button, Modal } from 'antd'
import TurnstileChallenge from '../components/TurnstileChallenge'
import { Field, Icon, Notice, SubmitButton, getError } from '../components/ui'
import { Link, navigate } from '../components/navigation'
import { useAuth } from '../context/AuthContext'
import './registration.css'

interface PendingReset {
  resetId: string
  email: string
  expiresIn: number
  retryAfter: number
}

type ForgotStep = 'request' | 'verify' | 'reset' | 'success'

export default function ForgotPasswordPage() {
  const { api, getGeneration } = useAuth()
  const active = useRef(true)
  const busy = useRef(false)
  const [step, setStep] = useState<ForgotStep>('request')
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')

  const [email, setEmail] = useState('')
  const [resetData, setResetData] = useState<PendingReset | null>(null)
  const [resetToken, setResetToken] = useState('')

  const [otp, setOtp] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmation, setConfirmation] = useState('')

  const [expiresAt, setExpiresAt] = useState(0)
  const [resendAt, setResendAt] = useState(0)
  const [now, setNow] = useState(Date.now)

  const [turnstileToken, setTurnstileToken] = useState<string | null>(null)
  const [challengeVersion, setChallengeVersion] = useState(0)

  useEffect(() => {
    active.current = true
    return () => { active.current = false }
  }, [])

  useEffect(() => {
    if (step !== 'verify') return
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [step])

  const secondsLeft = Math.max(0, Math.ceil((expiresAt - now) / 1000))
  const resendWait = Math.max(0, Math.ceil((resendAt - now) / 1000))

  function applyChallengeData(data: PendingReset) {
    const timestamp = Date.now()
    setResetData(data)
    setEmail(data.email)
    setOtp('')
    setNow(timestamp)
    setExpiresAt(timestamp + data.expiresIn * 1000)
    setResendAt(timestamp + data.retryAfter * 1000)
  }

  async function perform(task: (generation: number, token: string) => Promise<boolean>): Promise<boolean> {
    if (busy.current || !active.current) return false
    if (turnstileToken === null) {
      setError('Vui lòng hoàn tất xác minh bảo mật.')
      return false
    }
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

  async function handleSendOtp(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const targetEmail = email.trim()
    if (!targetEmail) return

    await perform(async () => {
      const data = await api.request<PendingReset>('/auth/forgot-password/otp', {
        method: 'POST',
        auth: false,
        body: { email: targetEmail },
        turnstileToken: turnstileToken ?? undefined,
      })
      if (!active.current) return false
      applyChallengeData(data)
      setStep('verify')
      setMessage(`Mã OTP 6 chữ số đã được gửi tới ${targetEmail}.`)
      return true
    })
  }

  async function handleVerifyOtp(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!resetData || !otp.trim()) return

    await perform(async () => {
      const result = await api.request<{ resetToken: string, message: string }>('/auth/forgot-password/verify-otp', {
        method: 'POST',
        auth: false,
        body: { resetId: resetData.resetId, otp: otp.trim() },
        turnstileToken: turnstileToken ?? undefined,
      })
      if (!active.current) return false
      setResetToken(result.resetToken)
      setStep('reset')
      setMessage('Xác thực OTP thành công! Vui lòng nhập mật khẩu mới.')
      return true
    })
  }

  async function handleResendOtp() {
    if (!resetData || resendWait > 0 || pending) return
    await perform(async () => {
      const data = await api.request<PendingReset>('/auth/forgot-password/resend-otp', {
        method: 'POST',
        auth: false,
        body: { resetId: resetData.resetId },
        turnstileToken: turnstileToken ?? undefined,
      })
      if (!active.current) return false
      applyChallengeData(data)
      setMessage('Đã gửi lại mã OTP mới đến email của bạn.')
      return true
    })
  }

  async function handleResetPassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!resetData || !resetToken) return
    if (newPassword !== confirmation) {
      setError('Mật khẩu xác nhận chưa khớp. Vui lòng nhập lại.')
      return
    }

    setPending(true)
    setError('')
    try {
      await api.request<{ message: string }>('/auth/forgot-password/reset', {
        method: 'POST',
        auth: false,
        body: {
          resetId: resetData.resetId,
          resetToken,
          newPassword,
        },
      })
      if (!active.current) return
      setStep('success')
    } catch (failure) {
      if (active.current) setError(getError(failure))
    } finally {
      if (active.current) setPending(false)
    }
  }

  const titles: Record<ForgotStep, string> = {
    request: 'Quên mật khẩu?',
    verify: 'Xác thực mã OTP',
    reset: 'Đặt mật khẩu mới',
    success: 'Thành công',
  }

  return (
    <Modal
      open
      centered
      width={480}
      footer={null}
      className="auth-dialog registration-dialog"
      title={<h1 id="page-title" className="auth-dialog-title" tabIndex={-1}>{titles[step]}</h1>}
      onCancel={() => { if (!pending) navigate('/login') }}
      closable={!pending}
      keyboard={!pending}
      mask={{ closable: !pending }}
      destroyOnHidden
    >
      <section className="auth-layout" aria-label={titles[step]}>
        <section className="auth-form-panel">
          <div className="auth-form-inner">
            {error && <Notice kind="error">{error}</Notice>}
            {message && <Notice kind="success">{message}</Notice>}

            {step === 'request' && (
              <>
                <p className="page-description">Nhập email đã đăng ký để nhận mã xác thực OTP qua hộp thư.</p>
                <form onSubmit={handleSendOtp}>
                  <fieldset disabled={pending}>
                    <Field
                      name="email"
                      label="Địa chỉ email"
                      type="email"
                      placeholder="ban@example.com"
                      autoComplete="email"
                      required
                      maxLength={254}
                      icon="mail"
                      value={email}
                      onChange={(e) => setEmail(e.target.value)}
                    />
                    <TurnstileChallenge onToken={setTurnstileToken} resetKey={challengeVersion}/>
                    <SubmitButton pending={pending} disabled={turnstileToken === null}>
                      Gửi mã OTP
                    </SubmitButton>
                  </fieldset>
                </form>
                <div style={{ marginTop: 16 }}>
                  <Link className="back-link" href="/login">
                    <span aria-hidden="true">←</span> Quay lại đăng nhập
                  </Link>
                </div>
              </>
            )}

            {step === 'verify' && (
              <>
                <div className="registration-email">
                  <p>Mã xác thực 6 chữ số đã được gửi tới <strong>{email}</strong>. Vui lòng kiểm tra hộp thư (kể cả thư mục Spam).</p>
                </div>
                <form onSubmit={handleVerifyOtp}>
                  <fieldset disabled={pending}>
                    <Field
                      name="otp"
                      label="Mã xác thực OTP (6 chữ số)"
                      type="text"
                      placeholder="Nhập 6 chữ số"
                      autoComplete="one-time-code"
                      inputMode="numeric"
                      required
                      maxLength={6}
                      pattern="[0-9]{6}"
                      title="Mã gồm 6 chữ số"
                      icon="lock"
                      autoFocus
                      value={otp}
                      onChange={(e) => setOtp(e.target.value.replace(/\D/g, '').slice(0, 6))}
                    />
                    <p className={`registration-expiry ${secondsLeft === 0 ? 'expired' : ''}`}>
                      {secondsLeft > 0
                        ? `Mã có hiệu lực trong ${Math.floor(secondsLeft / 60)}:${String(secondsLeft % 60).padStart(2, '0')}`
                        : 'Mã xác thực đã hết hạn. Vui lòng bấm gửi lại mã bên dưới.'}
                    </p>
                    <TurnstileChallenge onToken={setTurnstileToken} resetKey={challengeVersion}/>
                    <SubmitButton pending={pending} disabled={turnstileToken === null || otp.length !== 6}>
                      Xác nhận mã OTP
                    </SubmitButton>
                  </fieldset>
                </form>
                <div className="registration-secondary-actions">
                  <Button
                    type="link"
                    onClick={handleResendOtp}
                    disabled={pending || resendWait > 0}
                  >
                    {resendWait > 0 ? `Gửi lại mã sau (${resendWait}s)` : 'Gửi lại mã OTP'}
                  </Button>
                  <Button
                    type="link"
                    onClick={() => { setStep('request'); setError(''); setMessage(''); setOtp('') }}
                    disabled={pending}
                  >
                    Dùng email khác
                  </Button>
                </div>
              </>
            )}

            {step === 'reset' && (
              <>
                <p className="page-description">Xác thực thành công! Hãy tạo mật khẩu mới an toàn cho tài khoản của bạn.</p>
                <form onSubmit={handleResetPassword}>
                  <fieldset disabled={pending}>
                    <Field
                      name="newPassword"
                      label="Mật khẩu mới"
                      type="password"
                      placeholder="Nhập mật khẩu mới"
                      autoComplete="new-password"
                      required
                      minLength={8}
                      maxLength={64}
                      pattern="(?=.*[A-Za-z])(?=.*[0-9]).{8,64}"
                      title="8–64 ký tự, có ít nhất một chữ cái và một chữ số"
                      icon="lock"
                      autoFocus
                      value={newPassword}
                      onChange={(e) => setNewPassword(e.target.value)}
                    />
                    <Field
                      name="confirmation"
                      label="Xác nhận mật khẩu mới"
                      type="password"
                      autoComplete="new-password"
                      placeholder="Nhập lại mật khẩu mới"
                      required
                      maxLength={64}
                      icon="lock"
                      value={confirmation}
                      onChange={(e) => setConfirmation(e.target.value)}
                    />
                    <SubmitButton pending={pending} disabled={!newPassword || !confirmation}>
                      Lưu mật khẩu mới
                    </SubmitButton>
                  </fieldset>
                </form>
              </>
            )}

            {step === 'success' && (
              <div className="auth-success">
                <span className="success-circle">
                  <Icon name="check" size={30}/>
                </span>
                <h2>Đã đặt lại mật khẩu thành công!</h2>
                <p>Mật khẩu mới của bạn đã được cập nhật. Bạn có thể đăng nhập bằng mật khẩu mới ngay bây giờ.</p>
                <Button type="primary" block onClick={() => navigate('/login')}>
                  Đến trang đăng nhập <Icon name="arrow" size={18}/>
                </Button>
              </div>
            )}
          </div>
        </section>
      </section>
    </Modal>
  )
}
