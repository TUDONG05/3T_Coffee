import { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { createApiClient, isSession } from '../services/api'
import type { Session, UserInfo } from '../types'

const storageKey = '3t-coffee-session'

function readSession(): Session | null {
  try {
    const stored: unknown = JSON.parse(sessionStorage.getItem(storageKey) ?? 'null')
    return isSession(stored) ? stored : null
  } catch { return null }
}

type AuthValue = {
  session: Session | null
  api: ReturnType<typeof createApiClient>
  saveSession: (session: Session | null) => void
  updateUser: (user: UserInfo) => void
  logout: () => Promise<boolean>
  getGeneration: () => number
}

const AuthContext = createContext<AuthValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState(readSession)
  const current = useRef(session)
  const generation = useRef(0)
  const getGeneration = useCallback(() => generation.current, [])
  const persist = useCallback((next: Session | null) => {
    current.current = next
    setSession(next)
    try {
      if (next) sessionStorage.setItem(storageKey, JSON.stringify(next))
      else sessionStorage.removeItem(storageKey)
    } catch { /* In-memory sessions still work when browser storage is unavailable. */ }
  }, [])
  const saveSession = useCallback((next: Session | null) => {
    generation.current++
    persist(next)
  }, [persist])
  const [api] = useState(() => createApiClient({ getSession: () => current.current, getGeneration, saveSession: (next) => {
    if (!next) saveSession(null)
    else persist(next)
  } }))
  const updateUser = useCallback((user: UserInfo) => {
    if (current.current?.user.id === user.id) persist({ ...current.current, user })
  }, [persist])

  useEffect(() => {
    if (!current.current) return
    let cancelled = false
    const userId = current.current.user.id
    const originalUser = current.current.user
    api.request<UserInfo>('/users/me').then((user) => {
      if (!cancelled && current.current?.user.id === userId && current.current.user === originalUser) updateUser(user)
    }).catch(() => { /* The client clears expired sessions; pages expose recoverable request errors. */ })
    return () => { cancelled = true }
  }, [api, updateUser])

  const logout = async () => {
    window.google?.accounts.id.disableAutoSelect()
    const refreshToken = current.current?.refreshToken
    saveSession(null)
    if (!refreshToken) return true
    try {
      await api.request('/auth/logout', { method: 'POST', auth: false, body: { refreshToken } })
      return true
    } catch { return false }
  }

  return <AuthContext.Provider value={{ session, api, saveSession, updateUser, getGeneration, logout }}>
    {children}
  </AuthContext.Provider>
}

export function useAuth() {
  const value = useContext(AuthContext)
  if (!value) throw new Error('AuthProvider is required')
  return value
}
