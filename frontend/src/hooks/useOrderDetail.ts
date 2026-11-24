import { useEffect, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { createOrderDetailLoader } from '../services/orders'
import type { OrderDetailState } from '../services/orders'
import type { Order } from '../types'
import { createOrderTracker } from '../services/orderTracking'

const initial: OrderDetailState = { loading: true, data: null, error: '' }

export function useOrderDetail(id: number, attempt: number) {
  const { api, session, getGeneration } = useAuth()
  const key = JSON.stringify([session?.user.id, getGeneration(), id, attempt])
  const [state, setState] = useState({ key: '', value: initial })
  useEffect(() => {
    let latest = initial
    const loader = createOrderDetailLoader(path => api.request<Order>(path), value => {
      latest = value
      setState({ key, value })
    })
    const tracker = createOrderTracker({
      load: background => loader.load(id, background),
      getState: () => latest,
      isVisible: () => document.visibilityState === 'visible',
    })
    const visibility = () => { void tracker.visibilityChanged() }
    document.addEventListener('visibilitychange', visibility)
    window.addEventListener('focus', visibility)
    void tracker.start()
    return () => {
      tracker.stop()
      loader.cancel()
      document.removeEventListener('visibilitychange', visibility)
      window.removeEventListener('focus', visibility)
    }
  }, [api, key])
  return state.key === key ? state.value : initial
}
