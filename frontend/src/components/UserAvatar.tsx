import { useEffect, useState } from 'react'
import type { ReactNode } from 'react'
import { Avatar } from 'antd'
import { useAuth } from '../context/AuthContext'
import { isUploadedAvatar } from '../services/avatar'

// Object URLs for uploaded avatars, keyed by user and versioned URL, so each photo is fetched once.
const uploaded = new Map<string, string>()

export default function UserAvatar({ avatarUrl, size, className, fallback }: {
  avatarUrl?: string | null
  size: number
  className?: string
  fallback: ReactNode
}) {
  const { api, session } = useAuth()
  const owner = session?.user.id ?? 0
  const [source, setSource] = useState<string | null>(() => isUploadedAvatar(avatarUrl) ? uploaded.get(`${owner}:${avatarUrl}`) ?? null : avatarUrl ?? null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    setFailed(false)
    if (!avatarUrl) { setSource(null); return }
    if (!isUploadedAvatar(avatarUrl)) { setSource(avatarUrl); return }
    const cacheKey = `${owner}:${avatarUrl}`
    const cached = uploaded.get(cacheKey)
    if (cached) { setSource(cached); return }
    let cancelled = false
    setSource(null)
    api.request<Blob>(avatarUrl.replace(/^\/api/, ''), { responseType: 'blob' }).then((blob) => {
      const url = URL.createObjectURL(blob)
      uploaded.set(cacheKey, url)
      if (!cancelled) setSource(url)
    }).catch(() => { if (!cancelled) setFailed(true) })
    return () => { cancelled = true }
  }, [api, avatarUrl, owner])

  const image = source && !failed
    ? <img src={source} alt="" referrerPolicy="no-referrer" onError={() => setFailed(true)}/>
    : null
  return <Avatar className={className} size={size} src={image ?? undefined}>{fallback}</Avatar>
}
