import type { CartItem } from '../types'

export function cartItemKey(item: Pick<CartItem, 'productId' | 'options'>) {
  return JSON.stringify([item.productId, item.options || ''])
}

export function selectedCartSummary(items: CartItem[], unchecked: ReadonlySet<string>) {
  const selectedItems = items.filter(item => item.available !== false && !unchecked.has(cartItemKey(item)))
  const subtotal = selectedItems.reduce((sum, item) => sum + item.price * item.quantity, 0)
  const shippingFee = selectedItems.length === 0 || subtotal >= 200000 ? 0 : 15000
  return { selectedItems, subtotal, shippingFee, totalAmount: subtotal + shippingFee,
    productCount: new Set(selectedItems.map(item => item.productId)).size }
}

export function removeCartItem(items: CartItem[], productId: number, options = '') {
  return items.filter(item => item.productId !== productId || (item.options || '') !== options)
}

export function changeCartQuantity(items: CartItem[], productId: number, quantity: number, options = '') {
  if (!Number.isInteger(quantity)) return items
  if (quantity <= 0) return removeCartItem(items, productId, options)
  return items.map(item => item.productId === productId && (item.options || '') === options
    ? { ...item, quantity: Math.min(99, quantity) } : item)
}
