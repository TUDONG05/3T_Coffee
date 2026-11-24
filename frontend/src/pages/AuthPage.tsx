import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Button, Modal, Tabs } from 'antd'
import GoogleSignInButton from '../components/GoogleSignInButton'
import TurnstileChallenge from '../components/TurnstileChallenge'
import { Field, Icon, Notice, SubmitButton, getError } from '../components/ui'
import { Link, navigate } from '../components/navigation'
import { useAuth } from '../context/AuthContext'
import { isSession } from '../services/api'
import { orderDetailId } from '../services/orderNavigation'
import RegistrationPage from './RegistrationPage'
import ForgotPasswordPage from './ForgotPasswordPage'

export type AuthView = 'login' | 'register' | 'forgot-password' | 'reset-password'
const content = {
  login: { title: 'Đăng nhập', description: '', button: 'Đăng nhập' },
  register: { title: 'Đăng ký', description: '', button: 'Tạo tài khoản' },
  'forgot-password': { title: 'Quên mật khẩu?', description: 'Nhập email đã đăng ký để nhận liên kết đặt lại mật khẩu.', button: 'Gửi liên kết đặt lại' },
  'reset-password': { title: 'Đặt lại mật khẩu', description: '', button: 'Đặt lại mật khẩu' },
}

export default function AuthPage({ view }: { view: AuthView }) {
  if (view === 'register') return <RegistrationPage/>
  if (view === 'forgot-password') return <ForgotPasswordPage/>
  return <PasswordAuthPage view={view}/>
}

function PasswordAuthPage({ view }: { view: Exclude<AuthView, 'register'> }) {
  const { api, saveSession, getGeneration } = useAuth()
  const active = useRef(true)
  useEffect(() => { active.current = true; return () => { active.current = false } }, [])
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState(false)
  const [turnstileToken, setTurnstileToken] = useState<string | null>(null)
  const [challengeVersion, setChallengeVersion] = useState(0)
  const info = content[view]
  const token = new URLSearchParams(location.search).get('token') ?? ''

  function acceptSession(response: unknown, generation: number) {
    if (!active.current || generation !== getGeneration()) return false
    if (!isSession(response)) throw new Error('Không thể đọc thông tin đăng nhập từ máy chủ. Vui lòng thử lại.')
    saveSession(response)
    const next = new URLSearchParams(location.search).get('next')
    navigate(next && (['/cart', '/account', '/oder', '/account/password', '/admin', '/admin/orders', '/admin/products', '/admin/categories', '/admin/customers', '/admin/knowledge'].includes(next) || orderDetailId(next) !== null || /^\/products\/[1-9]\d*$/.test(next)) ? next : '/account', true)
    return true
  }

  async function signInWithGoogle(credential: string) {
    if (pending || !active.current) return false
    if (turnstileToken === null) { setError('Vui lòng hoàn tất xác minh bảo mật.'); return false }
    setPending(true); setError('')
    const generation = getGeneration()
    try {
      const response = await api.request<unknown>('/auth/google', { method: 'POST', auth: false, body: { credential }, turnstileToken })
      return acceptSession(response, generation)
    } catch (failure) {
      if (active.current) setError(getError(failure))
      return false
    } finally { if (active.current) { setPending(false); setTurnstileToken(null); setChallengeVersion((value) => value + 1) } }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (pending) return
    if (turnstileToken === null) { setError('Vui lòng hoàn tất xác minh bảo mật.'); return }
    const form = new FormData(event.currentTarget)
    const text = (key: string) => String(form.get(key) ?? '')
    setError('')
    if (view === 'reset-password') {
      if (text('password') !== text('confirmation')) { setError('Mật khẩu xác nhận chưa khớp. Vui lòng nhập lại.'); return }
    }
    setPending(true)
    const generation = getGeneration()
    try {
      let body: object
      if (view === 'login') body = { email: text('email').trim(), password: text('password') }
      else if (view === 'forgot-password') body = { email: text('email').trim() }
      else body = { token, newPassword: text('password') }
      const response = await api.request<unknown>(`/auth/${view}`, { method: 'POST', body, auth: false, turnstileToken })
      if (!active.current || generation !== getGeneration()) return
      if (view === 'login') {
        acceptSession(response, generation)
      } else setSuccess(true)
    } catch (failure) { if (active.current) setError(getError(failure)) }
    finally { if (active.current) { setPending(false); setTurnstileToken(null); setChallengeVersion((value) => value + 1) } }
  }

  const query = new URLSearchParams(location.search)
  return <Modal open centered width={480} footer={null} className="auth-dialog" title={<h1 id="page-title" className={view === 'login' ? 'sr-only' : 'auth-dialog-title'} tabIndex={-1}>{info.title}</h1>} onCancel={() => { if (!pending) navigate('/') }} closable={!pending} keyboard={!pending} mask={{ closable: !pending }} destroyOnHidden>
    <section className="auth-layout" aria-label={info.title}>
    <section className="auth-form-panel">
      <div className="auth-form-inner">
        {info.description && <p className="page-description">{info.description}</p>}
        {view === 'login' ? <Tabs className="account-auth-tabs" activeKey={view} onChange={(key) => navigate(`/${key}`)} items={[{ key: 'login', label: 'Đăng nhập' }, { key: 'register', label: 'Đăng ký' }]}/> : <Link className="back-link" href="/login"><span aria-hidden="true">←</span> Quay lại đăng nhập</Link>}
        {view === 'login' && query.has('changed') && <Notice kind="success">Đã đổi mật khẩu. Vui lòng đăng nhập lại bằng mật khẩu mới.</Notice>}
        {view === 'login' && query.has('logout') && <Notice kind="info">{query.get('logout') === 'local' ? 'Đã đăng xuất trên trình duyệt này. Máy chủ chưa xác nhận thu hồi phiên do mất kết nối.' : 'Bạn đã đăng xuất. Hẹn gặp lại!'}</Notice>}
        {error && <Notice>{error}</Notice>}
        {success ? <div className="auth-success">
          <span className="success-circle"><Icon name={view === 'forgot-password' ? 'mail' : 'check'} size={30}/></span>
          <h2>{view === 'forgot-password' ? 'Kiểm tra hộp thư của bạn' : 'Đã đặt lại mật khẩu'}</h2>
          <p>{view === 'forgot-password' ? 'Nếu email này đã được đăng ký, bạn sẽ nhận được liên kết đặt lại mật khẩu. Hãy kiểm tra cả thư mục spam. Liên kết có hiệu lực trong 30 phút.' : 'Mật khẩu mới đã được lưu. Bạn có thể đăng nhập lại ngay bây giờ.'}</p>
          {view === 'forgot-password' ? <Button block onClick={() => setSuccess(false)}>Sử dụng email khác hoặc gửi lại</Button> : <Button type="primary" block onClick={() => navigate('/login')}>Đến trang đăng nhập<Icon name="arrow" size={18}/></Button>}
        </div> : view === 'reset-password' && !token ? <div className="empty-state compact"><Icon name="lock" size={32}/><h2>Thiếu liên kết đặt lại mật khẩu</h2><p>Vui lòng mở liên kết trong email hoặc yêu cầu một liên kết mới.</p><Button type="primary" onClick={() => navigate('/forgot-password')}>Yêu cầu liên kết mới</Button></div> : <form onSubmit={submit}>
          <fieldset disabled={pending}>
            {view !== 'reset-password' && <Field name="email" label="Địa chỉ email" type="email" placeholder="ban@example.com" autoComplete="email" required maxLength={254} icon="mail"/>}
            {view !== 'forgot-password' && <Field name="password" label={view === 'reset-password' ? 'Mật khẩu mới' : 'Mật khẩu'} type="password" placeholder={view === 'login' ? 'Nhập mật khẩu của bạn' : 'Tạo mật khẩu an toàn'} autoComplete={view === 'login' ? 'current-password' : 'new-password'} required minLength={view === 'login' ? undefined : 8} maxLength={64} pattern={view === 'login' ? undefined : '(?=.*[A-Za-z])(?=.*[0-9]).{8,64}'} title="8–64 ký tự, có ít nhất một chữ cái và một chữ số" icon="lock"/>}
            {view === 'reset-password' && <Field name="confirmation" label="Xác nhận mật khẩu" type="password" autoComplete="new-password" placeholder="Nhập lại mật khẩu" required maxLength={64} icon="lock"/>}
            {view === 'login' && <div className="form-options"><Link href="/forgot-password">Quên mật khẩu?</Link></div>}
            <TurnstileChallenge onToken={setTurnstileToken} resetKey={challengeVersion}/>
            <SubmitButton pending={pending} disabled={turnstileToken === null}>{info.button}</SubmitButton>
          </fieldset>
          {view === 'reset-password' && <p className="auth-alternative">Liên kết hết hạn? <Link href="/forgot-password">Yêu cầu liên kết mới</Link></p>}
        </form>}
        {view === 'login' && <GoogleSignInButton disabled={pending || turnstileToken === null} onCredential={signInWithGoogle}/>}
      </div>
    </section>
    </section>
  </Modal>
}
