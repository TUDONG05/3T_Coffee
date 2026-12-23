import { useEffect, useId, useState } from 'react'
import type { ReactNode } from 'react'
import { Alert, Button, Form, Input } from 'antd'
import type { InputProps } from 'antd'
import type { TextAreaProps } from 'antd/es/input'

export type IconName = 'cup' | 'arrow' | 'user' | 'lock' | 'mail' | 'eye' | 'eye-off' | 'check' | 'logout' | 'users' | 'search' | 'chevron' | 'shield' | 'close' | 'leaf' | 'receipt' | 'tag' | 'book' | 'chart'

const paths: Record<IconName, ReactNode> = {
  cup: <><path d="M4 8h13v7a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5Z"/><path d="M17 9h2a3 3 0 0 1 0 6h-2M7 3v2m4-3v3m4-2v2M2 22h19"/></>,
  arrow: <><path d="M4 12h16m-6-6 6 6-6 6"/></>,
  user: <><circle cx="12" cy="8" r="4"/><path d="M4 21v-2a8 8 0 0 1 16 0v2"/></>,
  lock: <><rect x="5" y="10" width="14" height="11" rx="2"/><path d="M8 10V7a4 4 0 0 1 8 0v3m-4 5v2"/></>,
  mail: <><rect x="3" y="5" width="18" height="14" rx="2"/><path d="m3 6 9 7 9-7"/></>,
  eye: <><path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12Z"/><circle cx="12" cy="12" r="3"/></>,
  'eye-off': <><path d="m3 3 18 18M9 5.5a10 10 0 0 1 3-.5c6 0 10 7 10 7a19 19 0 0 1-3 3.7M6 6C3.5 8.5 2 12 2 12s4 7 10 7a11 11 0 0 0 5-1.3M10 10a3 3 0 0 0 4 4"/></>,
  check: <path d="m5 12 4 4L19 6"/>,
  logout: <><path d="M9 4H4v16h5m5-13 5 5-5 5m-5-5h13"/></>,
  users: <><circle cx="9" cy="8" r="3"/><path d="M2 21v-3a7 7 0 0 1 14 0v3M16 5a3 3 0 0 1 0 6m2 3a5 5 0 0 1 4 5v2"/></>,
  search: <><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/></>,
  chevron: <path d="m9 5 7 7-7 7"/>,
  shield: <><path d="m12 2 8 3v6c0 5-8 11-8 11S4 16 4 11V5Z"/><path d="m8 11 3 3 5-5"/></>,
  close: <path d="m6 6 12 12M6 18 18 6"/>,
  leaf: <><path d="M20 3S6 1 4 10c-2 8 7 12 12 6 4-5 4-13 4-13ZM5 19 16 8"/></>,
  receipt: <><path d="M6 3h12v18l-3-2-3 2-3-2-3 2Z"/><path d="M9 8h6m-6 4h6m-6 4h3"/></>,
  tag: <><path d="M3 12V4a1 1 0 0 1 1-1h8l9 9-9 9Z"/><circle cx="8" cy="8" r="1.5"/></>,
  book: <><path d="M4 4h6a3 3 0 0 1 3 3v13a2 2 0 0 0-2-2H4ZM20 4h-6a3 3 0 0 0-3 3"/><path d="M20 4v14h-7"/></>,
  chart: <><path d="M4 20h16M7 17v-5m5 5V6m5 11v-8"/></>,
}

export function Icon({ name, size = 20 }: { name: IconName, size?: number }) {
  return <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{paths[name]}</svg>
}

export function Field({ label, hint, error, icon, ...props }: InputProps & { label: string, hint?: string, error?: string, icon?: IconName }) {
  const id = useId()
  const shared = { ...props, id, prefix: icon ? <Icon name={icon} size={18}/> : undefined, 'aria-invalid': error ? true : undefined, 'aria-describedby': [error ? `${id}-error` : '', hint ? `${id}-hint` : ''].filter(Boolean).join(' ') || undefined }
  return <div className="field"><Form.Item layout="vertical" label={label} htmlFor={id} required={props.required} validateStatus={error ? 'error' : undefined} help={error ? <span id={`${id}-error`} role="alert">{error}</span> : undefined} extra={hint ? <span id={`${id}-hint`}>{hint}</span> : undefined}>
    {props.type === 'password' ? <Input.Password {...shared}/> : <Input {...shared}/>}
  </Form.Item></div>
}

export function TextAreaField({ label, hint, ...props }: TextAreaProps & { label: string, hint?: string }) {
  const id = useId()
  return <div className="field"><Form.Item layout="vertical" label={label} htmlFor={id} required={props.required} extra={hint ? <span id={`${id}-hint`}>{hint}</span> : undefined}>
    <Input.TextArea {...props} id={id} aria-describedby={hint ? `${id}-hint` : undefined}/>
  </Form.Item></div>
}

/** Transient message: hides itself after a few seconds unless `persist` is set (for states the user must act on). */
export function Notice({ children, kind = 'error', persist = false }: { children: ReactNode, kind?: 'error' | 'success' | 'info', persist?: boolean }) {
  const [visible, setVisible] = useState(true)
  const hideAfter = persist ? 0 : kind === 'error' ? 8000 : 5000
  useEffect(() => {
    setVisible(true)
    if (!hideAfter) return
    const timer = window.setTimeout(() => setVisible(false), hideAfter)
    return () => window.clearTimeout(timer)
  }, [children, hideAfter])
  if (!visible) return null
  return <Alert className="app-notice" type={kind} showIcon title={children} role={kind === 'error' ? 'alert' : 'status'}/>
}

export function SubmitButton({ pending, disabled = false, children }: { pending: boolean, disabled?: boolean, children: ReactNode }) {
  return <Button className="submit-button" type="primary" htmlType="submit" block loading={pending} disabled={pending || disabled} icon={!pending && <Icon name="arrow" size={18}/>} iconPlacement="end">{pending ? 'Đang xử lý…' : children}</Button>
}

export function getError(error: unknown) {
  return error instanceof Error ? error.message : 'Có lỗi xảy ra. Vui lòng thử lại.'
}
