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
