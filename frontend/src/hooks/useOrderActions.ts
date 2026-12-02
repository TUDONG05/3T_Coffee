import { useEffect, useRef, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { getError } from '../components/ui'
import { canPayOrder } from '../services/orders'
import { isPaymentExpired, resolveQrSource } from '../services/payment'
import type { Order } from '../types'

export function useOrderActions(onChanged: () => void) {
  const { api, getGeneration } = useAuth()
  const [paymentOrder, setPaymentOrder] = useState<Order | null>(null)
  const [paymentLoading, setPaymentLoading] = useState<number | null>(null)
  const [cancelling, setCancelling] = useState<number | null>(null)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const busy = useRef(false)
  const active = useRef(true)
  const changed = useRef(onChanged)
  changed.current = onChanged
  useEffect(() => { active.current = true; return () => { active.current = false } }, [])

  async function run(kind: 'pay' | 'cancel', order: Order) {
    if (busy.current) return
    busy.current = true
    if (kind === 'pay') setPaymentLoading(order.id)
    else setCancelling(order.id)
    setError('')
    setSuccess('')
    const expected = getGeneration()
    const current = () => active.current && expected === getGeneration()
    try {
      if (kind === 'cancel') {
        await api.request<Order>(`/orders/${order.id}/cancel`, { method: 'POST' })
        if (!current()) return
        setSuccess(`Đã hủy đơn ${order.orderCode}.`)
        changed.current()
      } else {
        let latest = await api.request<Order>(`/orders/${order.id}`)
        if (!current()) return
        if (!canPayOrder(latest)) { changed.current(); throw new Error('Trạng thái đơn đã thay đổi. Vui lòng kiểm tra lại.') }
        if (!latest.paymentInfo?.transactionCode
          || !resolveQrSource(latest.paymentInfo)
          || latest.paymentInfo.status !== 'PENDING'
          || isPaymentExpired(latest.paymentInfo.expiredAt)) {
          latest = await api.request<Order>(`/orders/${order.id}/payment/refresh`, { method: 'POST' })
          if (!current()) return
        }
        if (!latest.paymentInfo?.transactionCode || !resolveQrSource(latest.paymentInfo)) {
          throw new Error('Chưa tải được thông tin thanh toán. Vui lòng thử lại sau.')
        }
        setPaymentOrder(latest)
      }
    } catch (failure) {
      if (current()) {
        setError(getError(failure))
        if (kind === 'cancel') changed.current()
      }
    } finally {
      busy.current = false
      if (current()) { setPaymentLoading(null); setCancelling(null) }
    }
  }

  return {
    paymentOrder, paymentLoading, cancelling, error, success,
    disabled: paymentLoading !== null || cancelling !== null,
    openPayment: (order: Order) => run('pay', order),
    cancelOrder: (order: Order) => run('cancel', order),
    closePayment: () => { setPaymentOrder(null); changed.current() },
    paymentSucceeded: () => changed.current(),
  }
}
