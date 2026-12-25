import { useEffect, useRef, useState } from 'react'
import type { ChangeEvent, FormEvent } from 'react'
import { Button, Spin } from 'antd'
import { Field, Icon, Notice, SubmitButton, TextAreaField, getError } from '../components/ui'
import { Link } from '../components/navigation'
import { useAuth } from '../context/AuthContext'
import type { UserInfo } from '../types'
import { profileValues, validateProfile } from '../services/profile'
import { isUploadedAvatar, prepareAvatar, validateAvatarFile } from '../services/avatar'
import UserAvatar from '../components/UserAvatar'

export default function AccountPage({ password = false }: { password?: boolean }) {
  const { session, api, updateUser, getGeneration } = useAuth()
  const active = useRef(true)
  useEffect(() => { active.current = true; return () => { active.current = false } }, [])
  const [pending, setPending] = useState(false)
  const [avatarPending, setAvatarPending] = useState(false)
  const avatarInput = useRef<HTMLInputElement>(null)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const [loading, setLoading] = useState(!password)
  const [attempt, setAttempt] = useState(0)
  const [profile, setProfile] = useState({ fullName: session?.user.fullName ?? '', phone: session?.user.phone ?? '', deliveryAddress: session?.user.deliveryAddress ?? '' })
  const [savedProfile, setSavedProfile] = useState(profile)
  const [touched, setTouched] = useState({ fullName: false, phone: false })
  const fieldErrors = validateProfile(profile)
  const dirty = (Object.keys(profile) as (keyof typeof profile)[]).some(key => profile[key] !== savedProfile[key])

  function changeProfile(key: keyof typeof profile, value: string) {
    setProfile(previous => ({ ...previous, [key]: value }))
    setSuccess('')
    setError('')
  }

  function resetProfile() {
    setProfile({ ...savedProfile })
    setTouched({ fullName: false, phone: false })
    setError('')
    setSuccess('')
  }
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
      if (!cancelled) { updateUser(user); setProfile(profileValues(user)); setSavedProfile(profileValues(user)); setTouched({ fullName: false, phone: false }) }
    }).catch((failure: unknown) => { if (!cancelled) setError(getError(failure)) })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [api, password, attempt, updateUser])

  async function changeAvatar(task: () => Promise<UserInfo>, message: string) {
    setAvatarPending(true); setError(''); setSuccess('')
    const generation = getGeneration()
    try {
      const user = await task()
      if (!active.current || generation !== getGeneration()) return
      updateUser(user)
      setSuccess(message)
    } catch (failure) { if (active.current && generation === getGeneration()) setError(getError(failure)) }
    finally { if (active.current) setAvatarPending(false) }
  }

  async function chooseAvatar(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0]
    event.target.value = ''
    if (!file || avatarPending) return
    const invalid = validateAvatarFile(file)
    if (invalid) { setError(invalid); setSuccess(''); return }
    await changeAvatar(async () => {
      const form = new FormData()
      form.append('file', await prepareAvatar(file), 'avatar.jpg')
      return api.request<UserInfo>('/users/me/avatar', { method: 'PUT', body: form })
    }, 'Đã cập nhật ảnh đại diện.')
  }

  async function removeAvatar() {
    if (avatarPending) return
    await changeAvatar(() => api.request<UserInfo>('/users/me/avatar', { method: 'DELETE' }), 'Đã xóa ảnh đại diện.')
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (pending) return
    setError(''); setSuccess('')
    if (!password) {
      setTouched({ fullName: true, phone: true })
      if (fieldErrors.fullName || fieldErrors.phone) {
        const name = fieldErrors.fullName ? 'fullName' : 'phone'
        event.currentTarget.querySelector<HTMLInputElement>(`input[name="${name}"]`)?.focus()
        return
      }
    }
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
        setSuccess('Đổi mật khẩu thành công.')
      } else {
        const user = await api.request<UserInfo>('/users/me', { method: 'PUT', body: { fullName: profile.fullName.trim(), phone: profile.phone.trim() || null, deliveryAddress: profile.deliveryAddress.trim() || null } })
        if (!active.current || generation !== getGeneration()) return
        updateUser(user)
        setProfile(profileValues(user))
        setSavedProfile(profileValues(user))
        setTouched({ fullName: false, phone: false })
        setSuccess('Thông tin của bạn đã được cập nhật.')
      }
    } catch (failure) { if (active.current && generation === getGeneration()) setError(getError(failure)) }
    finally { if (active.current) setPending(false) }
  }

  return <>
    <section className="content-card profile-card">
      <h1 id="page-title" className="profile-title" tabIndex={-1}>{password ? 'Đổi mật khẩu' : 'Thông tin cá nhân'}</h1>

      {error && <Notice>{error}</Notice>}
      {success && <Notice kind="success">{success}</Notice>}
      {password && session?.user.passwordLoginEnabled === false ? <Notice kind="info" persist>Tài khoản này đăng nhập bằng Google. Bạn quản lý mật khẩu và khôi phục tài khoản tại <a href="https://myaccount.google.com/security" target="_blank" rel="noopener noreferrer">Tài khoản Google</a>.</Notice> : loading ? <div className="loading-state" role="status"><Spin/>Đang tải thông tin…</div> : <form onSubmit={submit}>
        <fieldset disabled={pending}>
          {password ? <>
            <Field label="Mật khẩu hiện tại" name="currentPassword" type="password" autoComplete="current-password" required maxLength={64} icon="lock" value={passwords.currentPassword} onChange={(e) => setPasswords((prev) => ({ ...prev, currentPassword: e.target.value }))}/>
            <Field label="Mật khẩu mới" name="newPassword" type="password" autoComplete="new-password" required minLength={8} maxLength={64} pattern="(?=.*[A-Za-z])(?=.*[0-9]).{8,64}" title="8–64 ký tự, có ít nhất một chữ cái và một chữ số" icon="lock" value={passwords.newPassword} onChange={(e) => setPasswords((prev) => ({ ...prev, newPassword: e.target.value }))}/>
            <Field label="Xác nhận mật khẩu mới" name="confirmation" type="password" autoComplete="new-password" required maxLength={64} icon="lock" value={passwords.confirmation} onChange={(e) => setPasswords((prev) => ({ ...prev, confirmation: e.target.value }))}/>
          </> : <>
            <div className="profile-identity">
              <UserAvatar size={62} avatarUrl={session?.user.avatarUrl} fallback={session?.user.fullName.trim().split(/\s+/).at(-1)?.charAt(0).toUpperCase() || 'T'}/>
              <div>
                <strong>{session?.user.fullName}</strong>
                <div className="avatar-actions">
                  <Button size="small" loading={avatarPending} disabled={pending} onClick={() => avatarInput.current?.click()}>Đổi ảnh</Button>
                  {isUploadedAvatar(session?.user.avatarUrl) && <Button size="small" type="text" danger disabled={avatarPending || pending} onClick={() => void removeAvatar()}>Xóa ảnh</Button>}
                  <input ref={avatarInput} type="file" hidden accept="image/jpeg,image/png,image/webp" onChange={(event) => void chooseAvatar(event)}/>
                </div>
              </div>
            </div>
            <Field label="Họ và tên" name="fullName" autoComplete="name" required maxLength={150} value={profile.fullName} error={touched.fullName ? fieldErrors.fullName : undefined} onBlur={() => setTouched(previous => ({ ...previous, fullName: true }))} onChange={(event) => changeProfile('fullName', event.target.value)}/>
            <Field label="Địa chỉ email" name="email" type="email" value={session?.user.email ?? ''} readOnly icon="mail"/>
            <Field label="Số điện thoại" name="phone" type="tel" autoComplete="tel" maxLength={30} value={profile.phone} error={touched.phone ? fieldErrors.phone : undefined} onBlur={() => setTouched(previous => ({ ...previous, phone: true }))} onChange={(event) => changeProfile('phone', event.target.value)} placeholder="Thêm số điện thoại của bạn"/>
            <TextAreaField label="Địa chỉ nhận hàng" name="deliveryAddress" autoComplete="street-address" rows={3} maxLength={500} value={profile.deliveryAddress} onChange={(event) => changeProfile('deliveryAddress', event.target.value)} placeholder="Số nhà, tên đường, phường/xã, tỉnh/thành phố"/>
          </>}
          <div className="form-actions"><div className="profile-action-buttons"><SubmitButton pending={pending}>{password ? 'Đổi mật khẩu' : 'Lưu thay đổi'}</SubmitButton>{!password && <Button htmlType="button" disabled={pending || !dirty} onClick={resetProfile}>Hủy thay đổi</Button>}</div>{password && <Link href="/account" className="text-link">Quay lại thông tin cá nhân<Icon name="chevron" size={16}/></Link>}</div>
        </fieldset>
      </form>}
      {error && !password && <Button className="retry-button" onClick={() => setAttempt(attempt + 1)} disabled={pending || loading}>Tải lại thông tin</Button>}
    </section>
  </>
}
