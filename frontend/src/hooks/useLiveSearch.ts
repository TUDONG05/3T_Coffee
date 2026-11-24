import { useEffect } from 'react'
import type { Dispatch, SetStateAction } from 'react'

export function useLiveSearch(
  input: string,
  query: string,
  setQuery: Dispatch<SetStateAction<string>>,
  setPage: Dispatch<SetStateAction<number>>,
) {
  useEffect(() => {
    const next = input.trim()
    if (next === query) return
    const apply = () => { setPage(0); setQuery(next) }
    if (!next) { apply(); return }
    const timer = window.setTimeout(apply, 300)
    return () => window.clearTimeout(timer)
  }, [input, query, setQuery, setPage])
}
