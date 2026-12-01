import { createContext, useContext, useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import type { CartItem, Product } from '../types'
import { useAuth } from './AuthContext'
import { navigate } from '../components/navigation'
import { cartItemKey } from '../services/cart'

interface CartResponse { items: CartItem[] }
interface CartContextType {
  items: CartItem[]
  loading: boolean
  pending: boolean
  error: string
  refreshCart: () => Promise<CartItem[]>
  addToCart: (product: Pick<Product, 'id'>, quantity?: number, options?: string) => Promise<boolean>
  removeFromCart: (productId: number, options?: string) => Promise<boolean>
  updateQuantity: (productId: number, quantity: number, options?: string) => Promise<boolean>
  clearCart: () => Promise<boolean>
  consumeOrder: (orderId: number) => Promise<boolean>
  totalCount: number
  subtotal: number
  shippingFee: number
  totalAmount: number
  isCartOpen: boolean
  setIsCartOpen: (open: boolean) => void
}
const CartContext = createContext<CartContextType | null>(null)

export function CartProvider({ children }: { children: ReactNode }) {
  const { session, api, getGeneration } = useAuth()
  const userId = session?.user.id
  const generation = getGeneration()
  const [state, setState] = useState<{ owner?: number, generation: number, items: CartItem[] }>({ generation: -1, items: [] })
  const [loading, setLoading] = useState(false)
  const [pending, setPending] = useState(false)
  const busy = useRef(false)
  const latest = useRef({ userId, generation })
  latest.current = { userId, generation }
  const [error, setError] = useState('')
  const [isCartOpen, setIsCartOpen] = useState(false)
  const requestVersion = useRef(0)
  const current = () => latest.current.userId === userId && getGeneration() === generation
  const items = state.owner === userId && state.generation === generation ? state.items : []
  const cleanupKey = `3t-cart-pending-order-${userId}`

  async function refreshCart() {
    if (!userId || !current()) return []
    const version = ++requestVersion.current
    const response = await api.request<CartResponse>('/cart')
    if (!current()) throw new Error('Phiên đăng nhập đã thay đổi.')
    if (version === requestVersion.current) setState({ owner: userId, generation, items: response.items })
    return response.items
  }

  useEffect(() => {
    let cancelled = false
    setError('')
    setIsCartOpen(false)
    busy.current = false
    setPending(false)
    if (!userId) { setLoading(false); return }
    setLoading(true)
    async function load() {
      let orderId: string | null = null
      try { orderId = sessionStorage.getItem(cleanupKey) } catch { /* Storage may be disabled. */ }
      if (orderId && /^\d+$/.test(orderId)) {
        await api.request('/cart/consume', { method: 'POST', body: { orderId: Number(orderId) } })
        if (current()) { try { sessionStorage.removeItem(cleanupKey) } catch { /* Ignore storage failures. */ } }
      }
      await refreshCart()
    }
    load().catch((failure: unknown) => {
      if (!cancelled && current()) setError(failure instanceof Error ? failure.message : 'Không thể tải giỏ hàng.')
    }).finally(() => { if (!cancelled && current()) setLoading(false) })
    return () => { cancelled = true; requestVersion.current++ }
  }, [userId, generation, api])

  async function mutate(work: () => Promise<unknown>, cleanup = false) {
    if (!userId) { navigate(`/login?next=${encodeURIComponent(location.pathname)}`); return false }
    if (!current() || busy.current || loading) return false
    if (!cleanup) {
      try {
        if (sessionStorage.getItem(cleanupKey)) {
          setError('Đơn hàng trước chưa đồng bộ giỏ. Vui lòng tải lại trang để đồng bộ trước khi tiếp tục.')
          return false
        }
      } catch { /* API writes still work when browser storage is disabled. */ }
    }
    busy.current = true
    setPending(true)
    setError('')
    try {
      await work()
      await refreshCart()
      return current()
    } catch (failure) {
      if (current()) setError(failure instanceof Error ? failure.message : 'Không thể cập nhật giỏ hàng.')
      return false
    } finally {
      if (current()) { busy.current = false; setPending(false) }
    }
  }

  function find(productId: number, options = '') {
    const key = cartItemKey({ productId, options })
    const item = items.find(value => cartItemKey(value) === key)
    if (!item?.id) throw new Error('Giỏ hàng đã thay đổi. Vui lòng tải lại.')
    return item
  }
  const addToCart: CartContextType['addToCart'] = (product, quantity = 1, options = '') => mutate(() => api.request('/cart/items', {
    method: 'POST', body: { productId: product.id, quantity, options: options.trim() },
  }))
  const removeFromCart = (productId: number, options = '') => mutate(() => api.request(`/cart/items/${find(productId, options).id}`, { method: 'DELETE' }))
  const updateQuantity = (productId: number, quantity: number, options = '') => mutate(() => api.request(`/cart/items/${find(productId, options).id}`, { method: 'PUT', body: { quantity } }))
  const clearCart = () => mutate(() => api.request('/cart', { method: 'DELETE' }))
  async function consumeOrder(orderId: number) {
    try { sessionStorage.setItem(cleanupKey, String(orderId)) } catch { /* Still try the API. */ }
    const result = await mutate(async () => {
      await api.request('/cart/consume', { method: 'POST', body: { orderId } })
      try { sessionStorage.removeItem(cleanupKey) } catch { /* Ignore storage failures. */ }
    }, true)
    if (!result && current()) setError('Đơn hàng đã được tạo, nhưng chưa đồng bộ được giỏ. Tải lại trang để thử đồng bộ, không đặt lại đơn.')
    return result
  }
  const subtotal = items.filter(item => item.available !== false).reduce((sum, item) => sum + item.price * item.quantity, 0)
  const shippingFee = subtotal === 0 || subtotal >= 200000 ? 0 : 15000
  return <CartContext.Provider value={{ items, loading, pending, error, refreshCart, addToCart, removeFromCart, updateQuantity, clearCart, consumeOrder,
    totalCount: new Set(items.map(item => item.productId)).size, subtotal, shippingFee, totalAmount: subtotal + shippingFee, isCartOpen, setIsCartOpen }}>{children}</CartContext.Provider>
}

export function useCart() {
  const value = useContext(CartContext)
  if (!value) throw new Error('useCart must be used within a CartProvider')
  return value
}
