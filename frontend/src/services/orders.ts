import type { Order, OrderPage } from '../types'
import { createResourceLoader } from './resource.ts'
import type { ResourceState } from './resource.ts'

export const ORDER_STATUSES = [
  { value: 'PENDING', label: 'Chờ xử lý', color: 'gold' },
  { value: 'CONFIRMED', label: 'Đã xác nhận', color: 'blue' },
  { value: 'PREPARING', label: 'Đang pha chế', color: 'cyan' },
  { value: 'SHIPPING', label: 'Đang giao hàng', color: 'orange' },
  { value: 'COMPLETED', label: 'Hoàn thành', color: 'green' },
  { value: 'CANCELLED', label: 'Đã hủy', color: 'red' },
]

export const PAYMENT_STATUSES: Record<string, { label: string, color: string }> = {
  UNPAID: { label: 'Chưa thanh toán', color: 'warning' },
  PAID: { label: 'Đã thanh toán', color: 'success' },
  FAILED: { label: 'Thanh toán thất bại', color: 'error' },
  REFUNDED: { label: 'Đã hoàn tiền', color: 'default' },
}

export interface OrderHistoryQuery { page: number, size?: number, status: string, search: string }
export type OrderHistoryState = ResourceState<OrderPage>
export type OrderDetailState = ResourceState<Order>

export function orderHistoryPath({ page, size = 10, status, search }: OrderHistoryQuery) {
  const params = new URLSearchParams({ page: String(page), size: String(size) })
  if (status) params.set('status', status)
  if (search.trim()) params.set('search', search.trim())
  return `/orders/my?${params}`
}

// Each page/filter/retry supersedes previous reads, including failures that arrive late.
export function createOrderHistoryLoader(request: (path: string) => Promise<OrderPage>, onChange: (state: OrderHistoryState) => void) {
  const loader = createResourceLoader(request, onChange, 'Không thể tải lịch sử đơn hàng.')
  return {
    load: (query: OrderHistoryQuery) => loader.load(orderHistoryPath(query)),
    cancel: loader.cancel,
  }
}

export function createOrderDetailLoader(request: (path: string) => Promise<Order>, onChange: (state: OrderDetailState) => void) {
  const loader = createResourceLoader(request, onChange, 'Không thể tải chi tiết đơn hàng.')
  return { load: (id: number, background = false) => loader.load(`/orders/${id}?includePayment=false`, background), cancel: loader.cancel }
}

export function canPayOrder(order: Pick<Order, 'paymentMethod' | 'paymentStatus' | 'status'>) {
  return order.paymentMethod === 'VIETQR' && order.paymentStatus === 'UNPAID'
    && ['PENDING', 'CONFIRMED', 'PREPARING', 'SHIPPING'].includes(order.status)
}

export function canCancelOrder(order: Pick<Order, 'paymentStatus' | 'status'>) {
  return order.paymentStatus === 'UNPAID' && ['PENDING', 'CONFIRMED'].includes(order.status)
}

export const ORDER_CREATED_EVENT = '3t:order-created'
export function notifyOrderCreated(order: Pick<Order, 'id' | 'userId'>, target: EventTarget = window) {
  target.dispatchEvent(new CustomEvent(ORDER_CREATED_EVENT, { detail: { orderId: order.id, userId: order.userId } }))
}

const currency = new Intl.NumberFormat('vi-VN')
export const formatOrderMoney = (amount: number) => `${currency.format(amount)} đ`
export function formatOrderDate(value: string) {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleString('vi-VN')
}
