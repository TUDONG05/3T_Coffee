import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Button, Empty, Input, Pagination, Select, Spin } from 'antd'
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons'
import { Notice, getError } from '../components/ui'
import { Link } from '../components/navigation'
import { useAuth } from '../context/AuthContext'
import { useOrderHistory } from '../hooks/useOrderHistory'
import { canPayOrder, ORDER_CREATED_EVENT, ORDER_STATUSES } from '../services/orders'
import OrderHistoryCard from '../components/orders/OrderHistoryCard'
import VietQRModal from '../components/VietQRModal'
import type { Order } from '../types'
import './orders.css'

export default function OrdersPage() {
  const { api, session, getGeneration } = useAuth()
  const [page, setPage] = useState(0)
  const [pageSize, setPageSize] = useState(10)
  const [status, setStatus] = useState('')
  const [search, setSearch] = useState('')
  const [input, setInput] = useState('')
  const [attempt, setAttempt] = useState(0)
  const { loading, data, error } = useOrderHistory({ page, size: pageSize, status, search }, attempt)
  const [paymentOrder, setPaymentOrder] = useState<Order | null>(null)
  const [paymentLoading, setPaymentLoading] = useState<number | null>(null)
  const [paymentError, setPaymentError] = useState('')
  const [cancelling, setCancelling] = useState<number | null>(null)
  const [success, setSuccess] = useState('')
  const paymentBusy = useRef(false)
  const active = useRef(true)
  useEffect(() => { active.current = true; return () => { active.current = false } }, [])
  useEffect(() => { if (data && page > 0 && page >= data.totalPages) setPage(Math.max(0, data.totalPages - 1)) }, [data, page])
  useEffect(() => {
    const created = (event: Event) => {
      if ((event as CustomEvent<{ userId: number }>).detail.userId !== session?.user.id) return
      setPage(0)
      setStatus('')
      setSearch('')
      setInput('')
      setAttempt(value => value + 1)
    }
    window.addEventListener(ORDER_CREATED_EVENT, created)
    return () => window.removeEventListener(ORDER_CREATED_EVENT, created)
  }, [session?.user.id])

  function submit(event: FormEvent) {
    event.preventDefault()
    setPage(0)
    setSearch(input.trim())
    setAttempt(value => value + 1)
  }
  function refresh() { setAttempt(value => value + 1) }

  async function openPayment(order: Order) {
    if (paymentBusy.current) return
    paymentBusy.current = true
    setPaymentLoading(order.id)
    setPaymentError('')
    const expected = getGeneration()
    try {
      const latest = await api.request<Order>(`/orders/${order.id}`)
      if (!active.current || expected !== getGeneration()) return
      if (!canPayOrder(latest)) { refresh(); throw new Error('Trạng thái đơn đã thay đổi. Vui lòng kiểm tra lại.') }
      if (!latest.paymentInfo?.transactionCode || !latest.paymentInfo.vietqrUrl) throw new Error('Chưa tải được thông tin thanh toán. Vui lòng thử lại sau.')
      setPaymentOrder(latest)
    } catch (failure) {
      if (active.current && expected === getGeneration()) setPaymentError(getError(failure))
    } finally {
      paymentBusy.current = false
      if (active.current) setPaymentLoading(null)
    }
  }

  async function cancelOrder(order: Order) {
    if (paymentBusy.current) return
    paymentBusy.current = true
    setCancelling(order.id)
    setPaymentError('')
    setSuccess('')
    const expected = getGeneration()
    try {
      await api.request<Order>(`/orders/${order.id}/cancel`, { method: 'POST' })
      if (!active.current || expected !== getGeneration()) return
      setSuccess(`Đã hủy đơn ${order.orderCode}.`)
      refresh()
    } catch (failure) {
      if (active.current && expected === getGeneration()) { setPaymentError(getError(failure)); refresh() }
    } finally {
      paymentBusy.current = false
      if (active.current) setCancelling(null)
    }
  }

  const filtered = !!status || !!search
  return <section className="orders-page" aria-labelledby="page-title">
    <div className="orders-heading">
      <h1 id="page-title" tabIndex={-1}>Đơn hàng của tôi</h1>
      <Button onClick={refresh} disabled={loading} icon={<ReloadOutlined/>}>Làm mới</Button>
    </div>
    <form className="orders-filters" onSubmit={submit}>
      <div className="orders-filter orders-filter-search">
        <label htmlFor="order-history-search">Mã đơn hàng</label>
        <Input id="order-history-search" placeholder="Nhập mã đơn hàng" maxLength={100}
          value={input} onChange={event => setInput(event.target.value)} allowClear
          onClear={() => { setInput(''); setSearch(''); setPage(0); refresh() }}/>
      </div>
      <div className="orders-filter">
        <label htmlFor="order-history-status">Trạng thái</label>
        <Select id="order-history-status" value={status}
          options={[{ value: '', label: 'Tất cả trạng thái' }, ...ORDER_STATUSES]}
          onChange={value => { setStatus(value); setPage(0) }}/>
      </div>
      <Button type="primary" htmlType="submit" icon={<SearchOutlined/>} loading={loading}>Tìm kiếm</Button>
    </form>
    {error && <Notice>{error} <Button type="link" onClick={refresh}>Thử lại</Button></Notice>}
    {paymentError && <Notice>{paymentError}</Notice>}
    {success && <Notice kind="success">{success}</Notice>}
    {loading ? (
      <div className="orders-loading" role="status"><Spin/><p>Đang tải lịch sử đơn hàng…</p></div>
    ) : error ? null : !data?.content.length ? (
      <div className="orders-empty">
        <Empty image={Empty.PRESENTED_IMAGE_SIMPLE}
          description={filtered ? 'Không tìm thấy đơn hàng phù hợp' : 'Bạn chưa có đơn hàng nào'}>
          {filtered ? (
            <Button onClick={() => { setInput(''); setSearch(''); setStatus(''); setPage(0); refresh() }}>Xóa bộ lọc</Button>
          ) : <Link href="/menu">Xem thực đơn</Link>}
        </Empty>
      </div>
    ) : <>
      <p className="orders-results-count" aria-live="polite">{data.totalElements} đơn hàng</p>
      <div className="orders-list">
        {data.content.map(order => (
          <OrderHistoryCard key={order.id} order={order} onPay={openPayment}
            paymentLoading={paymentLoading === order.id} paymentDisabled={paymentLoading !== null || cancelling !== null}
            onCancel={cancelOrder} cancelling={cancelling === order.id}/>
        ))}
      </div>
      <nav className="orders-pagination" aria-label="Phân trang lịch sử đơn hàng">
        <Pagination current={page + 1} pageSize={pageSize} total={data.totalElements}
          responsive showSizeChanger pageSizeOptions={[5, 10, 20]}
          showTotal={(total, range) => `${range[0]}–${range[1]} / ${total} đơn hàng`}
          onChange={(value, size) => {
            if (size !== pageSize) { setPageSize(size); setPage(0) }
            else setPage(value - 1)
          }}/>
      </nav>
    </>}
    {paymentOrder && (
      <VietQRModal key={paymentOrder.id} open onClose={() => { setPaymentOrder(null); refresh() }}
        paymentInfo={paymentOrder.paymentInfo || null} orderCode={paymentOrder.orderCode}
        amount={paymentOrder.totalAmount} onPaymentSuccess={refresh}/>
    )}
  </section>
}
