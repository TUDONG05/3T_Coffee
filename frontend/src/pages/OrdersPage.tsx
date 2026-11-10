import { useEffect, useState } from 'react'
import {
  Button,
  Card,
  Collapse,
  Empty,
  Pagination,
  Spin,
  Tag,
  Typography,
} from 'antd'
import {
  QrcodeOutlined,
  ShoppingOutlined,
} from '@ant-design/icons'
import { Notice, getError } from '../components/ui'
import { useAuth } from '../context/AuthContext'
import VietQRModal from '../components/VietQRModal'
import type { Order, OrderPage } from '../types'

const { Text, Title } = Typography

export default function OrdersPage() {
  const { api } = useAuth()
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [orderData, setOrderData] = useState<OrderPage | null>(null)
  const [page, setPage] = useState(0)

  // QR Modal state
  const [qrModalOpen, setQrModalOpen] = useState(false)
  const [selectedOrder, setSelectedOrder] = useState<Order | null>(null)

  function loadOrders() {
    setLoading(true)
    setError('')
    api.request<OrderPage>(`/orders/my?page=${page}&size=10`)
      .then((res) => {
        setOrderData(res)
      })
      .catch((err) => {
        setError(getError(err))
      })
      .finally(() => {
        setLoading(false)
      })
  }

  useEffect(() => {
    loadOrders()
  }, [api, page])

  function getStatusTag(status: string) {
    switch (status) {
      case 'PENDING':
        return <Tag color="gold">Chờ xử lý</Tag>
      case 'CONFIRMED':
        return <Tag color="blue">Đã xác nhận</Tag>
      case 'PREPARING':
        return <Tag color="cyan">Đang pha chế</Tag>
      case 'SHIPPING':
        return <Tag color="orange">Đang giao hàng</Tag>
      case 'COMPLETED':
        return <Tag color="green">Hoàn thành</Tag>
      case 'CANCELLED':
        return <Tag color="red">Đã hủy</Tag>
      default:
        return <Tag>{status}</Tag>
    }
  }

  function getPaymentStatusTag(status: string) {
    if (status === 'PAID') {
      return <Tag color="success">Đã thanh toán</Tag>
    }
    return <Tag color="warning">Chưa thanh toán</Tag>
  }

  function openPaymentModal(order: Order) {
    setSelectedOrder(order)
    setQrModalOpen(true)
  }

  return (
    <div className="orders-page" style={{ padding: '0 4px' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 20 }}>
        <div>
          <Title level={3} style={{ margin: 0, fontWeight: 700 }}>Đơn hàng của tôi</Title>
          <Text type="secondary">Theo dõi tiến độ và lịch sử đồ uống bạn đã đặt</Text>
        </div>
        <Button onClick={loadOrders} icon={<ShoppingOutlined />}>Làm mới</Button>
      </div>

      {error && <Notice kind="error">{error}</Notice>}

      {loading ? (
        <div style={{ textAlign: 'center', padding: '60px 0' }}>
          <Spin size="large" />
          <p style={{ marginTop: 12 }}>Đang tải danh sách đơn hàng…</p>
        </div>
      ) : !orderData || orderData.content.length === 0 ? (
        <Empty
          image={Empty.PRESENTED_IMAGE_SIMPLE}
          description="Bạn chưa có đơn hàng nào tại 3T Coffee"
        >
          <Button type="primary" href="/menu" style={{ background: '#b3261e', borderColor: '#b3261e' }}>
            Khám phá thực đơn
          </Button>
        </Empty>
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 18 }}>
          {orderData.content.map((order) => {
            const canPayVietQR = order.paymentMethod === 'VIETQR' && order.paymentStatus !== 'PAID' && order.status !== 'CANCELLED'

            return (
              <Card
                key={order.id}
                style={{ borderRadius: 12, boxShadow: '0 2px 8px rgba(0,0,0,0.04)' }}
                styles={{ body: { padding: '20px 24px' } }}
              >
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', flexWrap: 'wrap', gap: 12, marginBottom: 14 }}>
                  <div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 4 }}>
                      <strong style={{ fontSize: 16 }}>{order.orderCode}</strong>
                      {getStatusTag(order.status)}
                      {getPaymentStatusTag(order.paymentStatus)}
                    </div>
                    <Text type="secondary" style={{ fontSize: 13 }}>
                      Đặt lúc: {new Date(order.createdAt).toLocaleString('vi-VN')}
                    </Text>
                  </div>

                  <div style={{ textAlign: 'right' }}>
                    <div style={{ fontSize: 18, fontWeight: 700, color: '#b3261e' }}>
                      {order.totalAmount.toLocaleString('vi-VN')} đ
                    </div>
                    <Text type="secondary" style={{ fontSize: 12 }}>
                      {order.paymentMethod === 'VIETQR' ? 'Chuyển khoản VietQR' : 'Tiền mặt khi nhận hàng (COD)'}
                    </Text>
                  </div>
                </div>

                <div style={{ background: '#faf8f5', padding: '12px 16px', borderRadius: 8, marginBottom: 14 }}>
                  <div style={{ fontSize: 13, marginBottom: 4 }}>
                    <strong>Người nhận:</strong> {order.customerName} ({order.customerPhone})
                  </div>
                  <div style={{ fontSize: 13, marginBottom: 4 }}>
                    <strong>Địa chỉ:</strong> {order.shippingAddress}
                  </div>
                  {order.notes && (
                    <div style={{ fontSize: 13, color: '#666' }}>
                      <strong>Ghi chú:</strong> {order.notes}
                    </div>
                  )}
                </div>

                {/* Items preview */}
                <div style={{ marginBottom: 12 }}>
                  <Collapse ghost size="small" items={[
                    {
                      key: 'items',
                      label: (
                        <span style={{ fontWeight: 600, color: '#555' }}>
                          Chi tiết các món ({order.items.reduce((s, i) => s + i.quantity, 0)} món)
                        </span>
                      ),
                      children: (
                        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                          {order.items.map((item) => (
                            <div key={item.id} style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13 }}>
                              <span>
                                {item.productName} <strong>× {item.quantity}</strong>
                                {item.options ? <span style={{ color: '#888' }}> ({item.options})</span> : ''}
                              </span>
                              <span style={{ fontWeight: 600 }}>
                                {item.subtotal.toLocaleString('vi-VN')} đ
                              </span>
                            </div>
                          ))}
                          <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13, color: '#888', paddingTop: 6, borderTop: '1px dashed #e8e8e8' }}>
                            <span>Phí giao hàng:</span>
                            <span>{order.shippingFee === 0 ? 'Miễn phí' : `${order.shippingFee.toLocaleString('vi-VN')} đ`}</span>
                          </div>
                        </div>
                      ),
                    },
                  ]} />
                </div>

                {canPayVietQR && (
                  <div style={{ display: 'flex', justifyContent: 'flex-end', paddingTop: 8, borderTop: '1px solid #f0f0f0' }}>
                    <Button
                      type="primary"
                      icon={<QrcodeOutlined />}
                      style={{ background: '#b3261e', borderColor: '#b3261e' }}
                      onClick={() => openPaymentModal(order)}
                    >
                      Tiến hành quét mã VietQR để thanh toán
                    </Button>
                  </div>
                )}
              </Card>
            )
          })}

          {orderData.totalPages > 1 && (
            <div style={{ textAlign: 'center', marginTop: 16 }}>
              <Pagination
                current={page + 1}
                pageSize={10}
                total={orderData.totalElements}
                onChange={(p) => setPage(p - 1)}
                showSizeChanger={false}
              />
            </div>
          )}
        </div>
      )}

      {selectedOrder && (
        <VietQRModal
          open={qrModalOpen}
          onClose={() => {
            setQrModalOpen(false)
            setSelectedOrder(null)
            loadOrders()
          }}
          paymentInfo={selectedOrder.paymentInfo || null}
          orderCode={selectedOrder.orderCode}
          amount={selectedOrder.totalAmount}
          onPaymentSuccess={() => {
            loadOrders()
          }}
        />
      )}
    </div>
  )
}
