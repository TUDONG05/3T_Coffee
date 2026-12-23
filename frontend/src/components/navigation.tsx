import { useEffect, useState } from 'react'
import type { AnchorHTMLAttributes } from 'react'

export function navigate(to: string, replace = false) {
  if (replace) history.replaceState(null, '', to)
  else history.pushState(null, '', to)
  window.dispatchEvent(new Event('popstate'))
  window.scrollTo({ top: 0, behavior: 'instant' })
}

export function useRoute() {
  const [route, setRoute] = useState(() => location.pathname + location.search)
  useEffect(() => {
    const listener = () => setRoute(location.pathname + location.search)
    window.addEventListener('popstate', listener)
    return () => window.removeEventListener('popstate', listener)
  }, [])
  return route
}

export function Link({ href = '/', children, onClick, ...props }: AnchorHTMLAttributes<HTMLAnchorElement>) {
  return <a {...props} href={href} onClick={(event) => {
    onClick?.(event)
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey || props.target === '_blank') return
    event.preventDefault()
    navigate(href)
  }}>{children}</a>
}

export function Redirect({ to }: { to: string }) {
  useEffect(() => { navigate(to, true) }, [to])
  return <p className="route-loading" role="status">Đang chuyển trang…</p>
}

const authPaths = ['/login', '/register', '/forgot-password', '/reset-password']

/** Returns `next` only when it is an in-app path that is not itself an auth page. */
export function safeNext(next: string | null | undefined): string | null {
  if (!next || !next.startsWith('/') || next.startsWith('//') || /[\\\u0000-\u001f]/.test(next)) return null
  const pathname = next.split(/[?#]/)[0].replace(/\/$/, '') || '/'
  return authPaths.includes(pathname) ? null : next
}

/** Builds an auth link that returns to the page the user is on (or the `next` already carried by an auth page). */
export function withNext(to: string, route: string = location.pathname + location.search): string {
  const next = safeNext(route) ?? safeNext(new URLSearchParams(location.search).get('next'))
  return next ? `${to}?next=${encodeURIComponent(next)}` : to
}
