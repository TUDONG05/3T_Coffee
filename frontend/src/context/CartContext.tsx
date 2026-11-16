import { createContext, useContext, useEffect, useState } from 'react'
import type { ReactNode } from 'react'
import type { CartItem, Product, ProductDetail } from '../types'
import { changeCartQuantity, removeCartItem } from '../services/cart'

interface CartContextType {
  items: CartItem[]
  addToCart: (product: Product | ProductDetail, quantity?: number, options?: string) => void
  removeFromCart: (productId: number, options?: string) => void
  updateQuantity: (productId: number, quantity: number, options?: string) => void
  clearCart: () => void
  totalCount: number
  subtotal: number
  shippingFee: number
  totalAmount: number
  isCartOpen: boolean
  setIsCartOpen: (open: boolean) => void
}

const CartContext = createContext<CartContextType | null>(null)

const CART_STORAGE_KEY = '3t_coffee_cart_items'

export function CartProvider({ children }: { children: ReactNode }) {
  const [items, setItems] = useState<CartItem[]>(() => {
    try {
      const saved = localStorage.getItem(CART_STORAGE_KEY)
      if (saved) return JSON.parse(saved)
    } catch {
      // ignore
    }
    return []
  })
  const [isCartOpen, setIsCartOpen] = useState(false)

  useEffect(() => {
    try {
      localStorage.setItem(CART_STORAGE_KEY, JSON.stringify(items))
    } catch {
      // ignore
    }
  }, [items])

  function addToCart(product: Product | ProductDetail, quantity = 1, options = '') {
    if (!product.available || !Number.isInteger(quantity) || quantity < 1) return
    options = options.trim()
    quantity = Math.min(quantity, 99)
    setItems((prev) => {
      const idx = prev.findIndex((i) => i.productId === product.id && (i.options || '') === options)
      if (idx >= 0) {
        const copy = [...prev]
        copy[idx] = { ...copy[idx], quantity: Math.min(99, copy[idx].quantity + quantity) }
        return copy
      }
      return [
        ...prev,
        {
          productId: product.id,
          name: product.name,
          price: product.price,
          imageUrl: product.imageUrl,
          categoryName: product.categoryName,
          quantity,
          options,
        },
      ]
    })
  }

  function removeFromCart(productId: number, options = '') {
    setItems(prev => removeCartItem(prev, productId, options))
  }

  function updateQuantity(productId: number, quantity: number, options = '') {
    setItems(prev => changeCartQuantity(prev, productId, quantity, options))
  }

  function clearCart() {
    setItems([])
  }

  const totalCount = items.reduce((sum, i) => sum + i.quantity, 0)
  const subtotal = items.reduce((sum, i) => sum + i.price * i.quantity, 0)
  const shippingFee = subtotal === 0 ? 0 : subtotal >= 200000 ? 0 : 15000
  const totalAmount = subtotal + shippingFee

  return (
    <CartContext.Provider
      value={{
        items,
        addToCart,
        removeFromCart,
        updateQuantity,
        clearCart,
        totalCount,
        subtotal,
        shippingFee,
        totalAmount,
        isCartOpen,
        setIsCartOpen,
      }}
    >
      {children}
    </CartContext.Provider>
  )
}

export function useCart() {
  const ctx = useContext(CartContext)
  if (!ctx) {
    throw new Error('useCart must be used within a CartProvider')
  }
  return ctx
}
