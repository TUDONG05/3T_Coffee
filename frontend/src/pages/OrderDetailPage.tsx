import { useEffect, useState } from 'react'
import { Button, Spin } from 'antd'
import { ReloadOutlined } from '@ant-design/icons'
import { Link } from '../components/navigation'
import { Notice } from '../components/ui'
import OrderHistoryCard from '../components/orders/OrderHistoryCard'
import OrderPaymentModal from '../components/orders/OrderPaymentModal'
import OrderTracking from '../components/orders/OrderTracking'
import { useOrderDetail } from '../hooks/useOrderDetail'
import { useOrderActions } from '../hooks/useOrderActions'
import './orders.css'

export default function OrderDetailPage({ orderId }: { orderId: number }) {
  const [attempt, setAttempt] = useState(0)
  const { loading, data: order, error, status, refreshing } = useOrderDetail(orderId, attempt)
  const refresh = () => setAttempt(value => value + 1)
  const actions = useOrderActions(refresh)
  useEffect(() => {
    if (order) document.title = `${order.orderCode} | 3T Coffee`
    document.getElementById('page-title')?.focus({ preventScroll: true })
  }, [order?.orderCode])

  const message = status === 403 ? 'Bạn không có quyền xem đơn hàng này.'
    : status === 404 ? 'Không tìm thấy đơn hàng.' : error
  return <section className="orders-page" aria-labelledby="page-title">
    <div className="orders-heading">
      <Link className="order-detail-back" href="/oder">← Quay lại đơn hàng của tôi</Link>
      <h1 id="page-title" className="sr-only" tabIndex={-1}>Chi tiết đơn hàng</h1>
      <Button icon={<ReloadOutlined/>} onClick={refresh} disabled={loading || refreshing || actions.disabled}>Làm mới</Button>
    </div>
    {actions.error && <Notice>{actions.error}</Notice>}
    {actions.success && <Notice kind="success">{actions.success}</Notice>}
    {error && <Notice persist>{order ? 'Chưa cập nhật được trạng thái. Đang hiển thị dữ liệu đã tải gần nhất.' : message}
      {status !== 403 && status !== 404 && <Button type="link" onClick={refresh}>Thử lại</Button>}</Notice>}
    {loading ? <div className="orders-loading" role="status"><Spin/><p>Đang tải chi tiết đơn hàng…</p></div>
      : order ? <>
        <OrderTracking order={order}/>
        <OrderHistoryCard key={order.id} order={order} expanded
        onPay={actions.openPayment} paymentLoading={actions.paymentLoading === order.id}
        paymentDisabled={actions.disabled || !!error} onCancel={actions.cancelOrder} cancelling={actions.cancelling === order.id}/>
      </> : !error && <Notice persist>Không tìm thấy đơn hàng.</Notice>}
    <OrderPaymentModal actions={actions}/>
  </section>
}
