import { useEffect, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { createOrderHistoryLoader } from '../services/orders'
import type { OrderHistoryQuery, OrderHistoryState } from '../services/orders'
import type { OrderPage } from '../types'

const initial: OrderHistoryState = { loading: true, data: null, error: '' }

export function useOrderHistory(query: OrderHistoryQuery, attempt: number) {
  const { api, session, getGeneration } = useAuth()
  const key = JSON.stringify([session?.user.id, getGeneration(), query.page, query.size, query.status, query.search, attempt])
  const [state, setState] = useState({ key: '', value: initial })
  useEffect(() => {
    const loader = createOrderHistoryLoader(path => api.request<OrderPage>(path), value => setState({ key, value }))
    void loader.load(query)
    return () => loader.cancel()
  }, [api, key])
  return state.key === key ? state.value : initial
}
