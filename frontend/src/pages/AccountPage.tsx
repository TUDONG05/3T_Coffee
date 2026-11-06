import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Avatar, Button, Spin } from 'antd'
import { Field, Icon, Notice, SubmitButton, TextAreaField, getError } from '../components/ui'
import { Link } from '../components/navigation'
import { useAuth } from '../context/AuthContext'
import type { UserInfo } from '../types'

export default function AccountPage({ password = false }: { password?: boolean }) {
  const { session, api, updateUser, getGeneration } = useAuth()
  const active = useRef(true)
  useEffect(() => { active.current = true; return () => { active.current = false } }, [])
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const [loading, setLoading] = useState(!password)
  const [attempt, setAttempt] = useState(0)
  const [profile, setProfile] = useState({ fullName: session?.user.fullName ?? '', phone: session?.user.phone ?? '', deliveryAddress: session?.user.deliveryAddress ?? '' })
  const [passwords, setPasswords] = useState({ currentPassword: '', newPassword: '', confirmation: '' })

  useEffect(() => {
    setError('')
    setSuccess('')
    setPasswords({ currentPassword: '', newPassword: '', confirmation: '' })
  }, [password])

  useEffect(() => {
    if (password) return
    let cancelled = false
    setLoading(true)
    setError('')
    api.request<UserInfo>('/users/me').then((user) => {
      if (!cancelled) { updateUser(user); setProfile({ fullName: user.fullName, phone: user.phone ?? '', deliveryAddress: user.deliveryAddress ?? '' }) }
    }).catch((failure: unknown) => { if (!cancelled) setError(getError(failure)) })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [api, password, attempt, updateUser])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (pending) return
    setError(''); setSuccess('')
    if (password && passwords.newPassword !== passwords.confirmation) {
      setError('Mật khẩu xác nhận chưa khớp.')
      return
    }
    setPending(true)
    const generation = getGeneration()
    try {
      if (password) {
        await api.request('/users/me/password', {
          method: 'PUT',
          body: { currentPassword: passwords.currentPassword, newPassword: passwords.newPassword }
        })
        if (!active.current || generation !== getGeneration()) return
        setPasswords({ currentPassword: '', newPassword: '', confirmation: '' })
        setSuccess('Đổi mật khẩu thành công! Bạn có thể tiếp tục sử dụng mà không cần đăng nhập lại.')
      } else {
        const user = await api.request<UserInfo>('/users/me', { method: 'PUT', body: { fullName: profile.fullName.trim(), phone: profile.phone.trim() || null, deliveryAddress: profile.deliveryAddress.trim() || null } })
        if (!active.current || generation !== getGeneration()) return
        updateUser(user)
        setProfile({ fullName: user.fullName, phone: user.phone ?? '', deliveryAddress: user.deliveryAddress ?? '' })
        setSuccess('Thông tin của bạn đã được cập nhật.')
      }
    } catch (failure) { if (active.current) setError(getError(failure)) }
    finally { if (active.current) setPending(false) }
  }

  return <>
    <div className="section-heading"><div><h1 id="page-title" tabIndex={-1}>{password ? 'Đổi mật khẩu' : 'Thông tin cá nhân'}</h1><p>{password ? 'Giữ tài khoản an toàn với một mật khẩu riêng biệt.' : 'Một vài thông tin để chúng mình hiểu bạn hơn.'}</p></div><span className="section-icon"><Icon name={password ? 'lock' : 'user'} size={25}/></span></div>
    <section className="content-card profile-card">
      <div className="card-heading"><h2>{password ? 'Cập nhật mật khẩu' : 'Hồ sơ của bạn'}</h2><span>{password ? 'Bảo mật tài khoản' : 'Thông tin tài khoản'}</span></div>
      {error && <Notice>{error}</Notice>}
      {success && <Notice kind="success">{success}</Notice>}
      {password && session?.user.passwordLoginEnabled === false ? <Notice kind="info">Tài khoản này đăng nhập bằng Google. Bạn quản lý mật khẩu và khôi phục tài khoản tại <a href="https://myaccount.google.com/security" target="_blank" rel="noopener noreferrer">Tài khoản Google</a>.</Notice> : loading ? <div className="loading-state" role="status"><Spin/>Đang tải thông tin…</div> : <form onSubmit={submit}>
        <fieldset disabled={pending}>
          {password ? <>
            <Field label="Mật khẩu hiện tại" name="currentPassword" type="password" autoComplete="current-password" required maxLength={64} icon="lock" value={passwords.currentPassword} onChange={(e) => setPasswords((prev) => ({ ...prev, currentPassword: e.target.value }))}/>
            <Field label="Mật khẩu mới" name="newPassword" type="password" autoComplete="new-password" required minLength={8} maxLength={64} pattern="(?=.*[A-Za-z])(?=.*[0-9]).{8,64}" title="8–64 ký tự, có ít nhất một chữ cái và một chữ số" icon="lock" value={passwords.newPassword} onChange={(e) => setPasswords((prev) => ({ ...prev, newPassword: e.target.value }))}/>
            <Field label="Xác nhận mật khẩu mới" name="confirmation" type="password" autoComplete="new-password" required maxLength={64} icon="lock" value={passwords.confirmation} onChange={(e) => setPasswords((prev) => ({ ...prev, confirmation: e.target.value }))}/>
            <Notice kind="info">Mật khẩu mới cần từ 8–64 ký tự, bao gồm ít nhất một chữ cái và một chữ số.</Notice>
          </> : <>
            <div className="profile-identity"><Avatar size={62}>{session?.user.fullName.trim().charAt(0).toUpperCase() || 'T'}</Avatar><div><strong>{session?.user.fullName}</strong><span>{session?.user.roles.includes('ADMIN') ? 'Quản trị viên' : 'Khách hàng 3T Coffee'}</span></div></div>
            <Field label="Họ và tên" name="fullName" autoComplete="name" required maxLength={150} value={profile.fullName} onChange={(event) => setProfile({ ...profile, fullName: event.target.value })}/>
            <Field label="Địa chỉ email" name="email" type="email" value={session?.user.email ?? ''} readOnly hint="Email dùng để đăng nhập và nhận liên kết khôi phục mật khẩu." icon="mail"/>
            <Field label="Số điện thoại" name="phone" type="tel" autoComplete="tel" maxLength={30} value={profile.phone} onChange={(event) => setProfile({ ...profile, phone: event.target.value })} placeholder="Thêm số điện thoại của bạn"/>
            <TextAreaField label="Địa chỉ nhận hàng" name="deliveryAddress" autoComplete="street-address" rows={3} maxLength={500} value={profile.deliveryAddress} onChange={(event) => setProfile({ ...profile, deliveryAddress: event.target.value })} placeholder="Số nhà, tên đường, phường/xã, tỉnh/thành phố" hint="Địa chỉ nhận hàng mặc định, tối đa 500 ký tự. Để trống nếu bạn chưa muốn lưu địa chỉ."/>
          </>}
          <div className="form-actions"><SubmitButton pending={pending}>{password ? 'Đổi mật khẩu' : 'Lưu thay đổi'}</SubmitButton>{password ? <Link href="/account" className="text-link">Quay lại thông tin cá nhân<Icon name="chevron" size={16}/></Link> : session?.user.passwordLoginEnabled !== false && <Link href="/account/password" className="text-link">Đổi mật khẩu<Icon name="chevron" size={16}/></Link>}</div>
        </fieldset>
      </form>}
      {error && !password && <Button className="retry-button" onClick={() => setAttempt(attempt + 1)} disabled={pending || loading}>Tải lại thông tin</Button>}
    </section>
    <p className="account-note"><Icon name="shield" size={17}/> Không chia sẻ mật khẩu hoặc liên kết khôi phục tài khoản với người khác.</p>
  </>
}
