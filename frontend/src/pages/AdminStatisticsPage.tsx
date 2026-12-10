import { useEffect, useMemo, useState } from 'react'
import { Alert, Button, Empty, Select, Spin, Table } from 'antd'
import { BarChartOutlined, DollarOutlined, DownloadOutlined, ReloadOutlined, ShoppingCartOutlined, TagsOutlined, TeamOutlined } from '@ant-design/icons'
import { useAuth } from '../context/AuthContext'
import { getError } from '../components/ui'
import { ORDER_STATUSES, formatOrderMoney as money } from '../services/orders'
import type { Order, OrderPage } from '../types'
import './statistics.css'

const dayKey = (date: Date) => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
const paid = (order: Order) => order.paymentStatus === 'PAID' && order.status !== 'CANCELLED'
const colors = ['#e3b34f', '#8baac1', '#80b6b1', '#b395cb', '#d50032', '#9b9b9b']

export default function AdminStatisticsPage() {
  const { api } = useAuth()
  const [orders, setOrders] = useState<Order[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)
  const [period, setPeriod] = useState<number | 'custom'>(30)
  const [from, setFrom] = useState(() => {
    const date = new Date()
    date.setDate(date.getDate() - 29)
    return dayKey(date)
  })
  const [end, setEnd] = useState(() => dayKey(new Date()))
  const days = Math.round((new Date(`${end}T00:00:00`).getTime() - new Date(`${from}T00:00:00`).getTime()) / 86400000) + 1

  function selectPeriod(value: number | 'custom') {
    setPeriod(value)
    if (value === 'custom') return
    const today = new Date()
    setEnd(dayKey(today))
    today.setDate(today.getDate() - value + 1)
    setFrom(dayKey(today))
  }

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setError('')
    async function load() {
      try {
        const all: Order[] = []
        let page = 0
        let totalPages = 1
        do {
          const result = await api.request<OrderPage>(`/orders/admin?page=${page}&size=100&sort=createdAt,desc&sort=id,desc`)
          if (cancelled) return
          all.push(...result.content)
          totalPages = result.totalPages
          page++
        } while (page < totalPages)
        setOrders([...new Map(all.map(order => [order.id, order])).values()])
      } catch (err) {
        if (!cancelled) setError(getError(err))
      } finally {
        if (!cancelled) setLoading(false)
      }
    }
    void load()
    return () => { cancelled = true }
  }, [api, attempt])

  const stats = useMemo(() => {
    const finish = new Date(`${end}T00:00:00`)
    finish.setDate(finish.getDate() + 1)
    const start = new Date(finish)
    start.setDate(start.getDate() - days)
    const previous = new Date(start)
    previous.setDate(previous.getDate() - days)
    const inRange = (order: Order, from: Date, to: Date) => {
      const time = new Date(order.createdAt).getTime()
      return time >= from.getTime() && time < to.getTime()
    }
    const current = orders.filter(order => inRange(order, start, finish))
    const before = orders.filter(order => inRange(order, previous, start))
    const metrics = (rows: Order[]) => {
      const settled = rows.filter(paid)
      const revenue = settled.reduce((sum, order) => sum + order.totalAmount, 0)
      return [revenue, rows.length, settled.length ? revenue / settled.length : 0, new Set(rows.map(order => order.userId)).size]
    }
    const buckets = Array.from({ length: days }, (_, index) => {
      const date = new Date(start)
      date.setDate(date.getDate() + index)
      return { key: dayKey(date), label: date.toLocaleDateString('vi-VN', { day: '2-digit', month: '2-digit' }), revenue: 0 }
    })
    const products = new Map<number, { id: number; name: string; quantity: number; revenue: number }>()
    for (const order of current.filter(paid)) {
      const bucket = buckets.find(item => item.key === dayKey(new Date(order.createdAt)))
      if (bucket) bucket.revenue += order.totalAmount
      for (const item of order.items) {
        const product = products.get(item.productId) ?? { id: item.productId, name: item.productName, quantity: 0, revenue: 0 }
        product.quantity += item.quantity
        product.revenue += item.subtotal
        products.set(item.productId, product)
      }
    }
    return { start, current, values: metrics(current), previous: metrics(before), buckets,
      products: [...products.values()].sort((a, b) => b.quantity - a.quantity || b.revenue - a.revenue).slice(0, 5),
      statuses: ORDER_STATUSES.map((status, index) => ({ ...status, color: colors[index], count: current.filter(order => order.status === status.value).length })) }
  }, [orders, days, end])

  function exportReport() {
    const rows = [['Ngày', 'Doanh thu (VND)'], ...stats.buckets.map(bucket => [bucket.key, String(bucket.revenue)])]
    const blob = new Blob(['\uFEFF' + rows.map(row => row.join(',')).join('\r\n')], { type: 'text/csv;charset=utf-8;' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `3t-coffee-thong-ke-${from}-${end}.csv`
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  }

  const max = Math.max(...stats.buckets.map(bucket => bucket.revenue), 1)
  const points = stats.buckets.map((bucket, index) => `${54 + index * 630 / Math.max(days - 1, 1)},${210 - bucket.revenue / max * 170}`)
  const icons = [<DollarOutlined />, <ShoppingCartOutlined />, <TagsOutlined />, <TeamOutlined />]
  let angle = 0
  const gradient = stats.statuses.filter(status => status.count).map(status => {
    const from = angle
    angle += status.count / Math.max(stats.current.length, 1) * 360
    return `${status.color} ${from}deg ${angle}deg`
  }).join(',')

  return <section className="statistics-page">
    <header className="statistics-heading">
      <div><p className="statistics-eyebrow">TỔNG QUAN KINH DOANH</p><h1 id="page-title" tabIndex={-1}>Thống kê</h1><p>Theo dõi hiệu quả kinh doanh của 3T Coffee</p></div>
      <div className="statistics-actions"><Button icon={<ReloadOutlined />} onClick={() => setAttempt(value => value + 1)} loading={loading} aria-label="Tải lại thống kê" /><Button icon={<DownloadOutlined />} onClick={exportReport} disabled={loading || !!error || !stats.current.length}>Xuất báo cáo</Button></div>
    </header>
    <div className="statistics-filters">
      <Select<number | 'custom'> aria-label="Khoảng thời gian" value={period} onChange={selectPeriod} options={[{ value: 1, label: 'Hôm nay' }, { value: 7, label: '7 ngày' }, { value: 30, label: '30 ngày' }, { value: 'custom', label: 'Tùy chọn' }]} />
      <label>Từ ngày <input type="date" value={from} min="1900-01-01" max={end} onChange={event => {
        const value = event.target.value
        if (value && value >= '1900-01-01' && value <= end) { setFrom(value); setPeriod('custom') }
      }} /></label>
      <label>Đến ngày <input type="date" value={end} min={from} max="9999-12-31" onChange={event => {
        const value = event.target.value
        if (value && value >= from && value <= '9999-12-31') { setEnd(value); setPeriod('custom') }
      }} /></label>
      <span>{stats.start.toLocaleDateString('vi-VN')} – {new Date(`${end}T00:00:00`).toLocaleDateString('vi-VN')}</span>
    </div>
    {error ? <Alert type="error" showIcon title="Không thể tải thống kê" description={error} action={<Button onClick={() => setAttempt(value => value + 1)}>Thử lại</Button>} /> : <Spin spinning={loading}>
      <div className="statistics-metrics">
        {['Doanh thu', 'Đơn hàng', 'Giá trị đơn trung bình', 'Khách hàng đặt đơn'].map((label, index) => {
          const prior = stats.previous[index]
          const change = prior ? (stats.values[index] - prior) / prior * 100 : null
          return <article className="statistics-metric" key={label}><span className="statistics-metric-icon">{icons[index]}</span><div><p>{label}</p><strong>{index === 0 || index === 2 ? money(Math.round(stats.values[index])) : stats.values[index].toLocaleString('vi-VN')}</strong><small className={change === null || change === 0 ? '' : change > 0 ? 'positive' : 'negative'}>{change === null ? 'Chưa có dữ liệu kỳ trước' : `${change > 0 ? '↑ +' : change < 0 ? '↓ ' : ''}${change.toLocaleString('vi-VN', { maximumFractionDigits: 1 })}% so với kỳ trước`}</small></div></article>
        })}
      </div>
      <div className="statistics-charts">
        <article className="statistics-panel"><h2>Doanh thu theo ngày</h2><p>Đơn đã thanh toán, không bao gồm đơn hủy</p>
          <div className="statistics-chart"><svg viewBox="0 0 710 250" role="img" aria-label={`Biểu đồ doanh thu ${days} ngày, tổng ${money(stats.values[0])}`}>
            <defs><linearGradient id="revenue-fill" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stopColor="#d50032" stopOpacity=".22"/><stop offset="100%" stopColor="#d50032" stopOpacity=".02"/></linearGradient></defs>
            {[0, 1, 2, 3, 4].map(tick => <g key={tick}><line x1="54" x2="684" y1={210 - tick * 42.5} y2={210 - tick * 42.5} stroke="#eee"/><text x="46" y={214 - tick * 42.5} textAnchor="end">{new Intl.NumberFormat('vi-VN', { notation: 'compact', maximumFractionDigits: 1 }).format(max * tick / 4)}</text></g>)}
            <polygon points={`54,210 ${points.join(' ')} 684,210`} fill="url(#revenue-fill)" />
            <polyline points={points.join(' ')} fill="none" stroke="#d50032" strokeWidth="3" strokeLinejoin="round" />
            {stats.buckets.map((bucket, index) => <g key={bucket.key}><circle cx={54 + index * 630 / Math.max(days - 1, 1)} cy={210 - bucket.revenue / max * 170} r="3.5" fill="white" stroke="#d50032" strokeWidth="2"><title>{bucket.label}: {money(bucket.revenue)}</title></circle>{(index % Math.ceil(days / 6) === 0 || index === days - 1) && <text x={54 + index * 630 / Math.max(days - 1, 1)} y="238" textAnchor="middle">{bucket.label}</text>}</g>)}
          </svg></div>
        </article>
        <article className="statistics-panel"><h2>Trạng thái đơn hàng</h2><p>Phân bổ đơn trong kỳ</p><div className="statistics-distribution"><div className="statistics-donut" role="img" aria-label={stats.statuses.map(status => `${status.label}: ${status.count}`).join(', ')} style={{ background: gradient ? `conic-gradient(${gradient})` : '#ece7e5' }}><div><strong>{stats.current.length}</strong><span>đơn hàng</span></div></div><ul>{stats.statuses.map(status => <li key={status.value}><span className="statistics-dot" style={{ background: status.color }}/><span>{status.label}</span><b>{status.count}</b></li>)}</ul></div></article>
      </div>
      <article className="statistics-panel statistics-products"><div className="statistics-panel-heading"><div><h2>Sản phẩm bán chạy</h2><p>Top 5 theo số lượng từ đơn đã thanh toán, chưa hủy</p></div><BarChartOutlined /></div><Table rowKey="id" dataSource={stats.products} pagination={false} scroll={{ x: 460 }} locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có sản phẩm bán ra trong khoảng thời gian này" /> }} columns={[
        { title: 'Sản phẩm', dataIndex: 'name', render: (name: string, _, index) => <span className="statistics-product-name"><span>{String(index + 1).padStart(2, '0')}</span>{name}</span> },
        { title: 'Số lượng', dataIndex: 'quantity', align: 'right' },
        { title: 'Doanh thu sản phẩm', dataIndex: 'revenue', align: 'right', render: money },
      ]}/></article>
      <p className="statistics-note">Thống kê theo ngày tạo đơn. Doanh thu gồm phí giao hàng; doanh thu sản phẩm không gồm phí giao hàng. Giá trị đơn trung bình tính trên đơn đã thanh toán, chưa hủy. Khách hàng là số tài khoản đặt đơn trong kỳ.</p>
    </Spin>}
  </section>
}
