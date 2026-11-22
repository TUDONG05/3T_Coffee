import { ApiError } from './api.ts'

export interface ResourceState<T> {
  loading: boolean
  data: T | null
  error: string
  status?: number
  refreshing?: boolean
}

export function createResourceLoader<T>(request: (path: string) => Promise<T>, onChange: (state: ResourceState<T>) => void, fallback: string) {
  let version = 0
  let snapshot: ResourceState<T> = { loading: true, data: null, error: '' }
  function publish(state: ResourceState<T>) { snapshot = state; onChange(state) }
  return {
    async load(path: string, background = false) {
      const expected = ++version
      const previous = snapshot.data
      publish({ loading: !background || previous === null, data: background ? previous : null, error: '', refreshing: background && previous !== null })
      try {
        const data = await request(path)
        if (version === expected) publish({ loading: false, data, error: '', refreshing: false })
      } catch (failure) {
        const status = failure instanceof ApiError ? failure.status : 0
        if (version === expected) publish({
          loading: false, data: background && (status === 0 || status >= 500) ? previous : null,
          error: failure instanceof Error ? failure.message : fallback,
          status, refreshing: false,
        })
      }
    },
    cancel() { version++ },
  }
}
