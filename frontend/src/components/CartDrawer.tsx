import { useState } from 'react'
import {
  Button,
  Divider,
  Drawer,
  Empty,
  Progress,
  Typography,
} from 'antd'
import {
  DeleteOutlined,
  MinusOutlined,
  PlusOutlined,
  ShoppingCartOutlined,
} from '@ant-design/icons'
import { useAuth } from '../context/AuthContext'
import { useCart } from '../context/CartContext'
import CheckoutModal from './CheckoutModal'
import VietQRModal from './VietQRModal'
import type { Order } from '../types'
import { notifyOrderCreated } from '../services/orders'
import { navigate } from './navigation'

const { Text } = Typography

export default function CartDrawer() {
  const { session } = useAuth()
  const {
    items,
    removeFromCart,
    updateQuantity,
    totalCount,
    subtotal,
    shippingFee,
    totalAmount,
    isCartOpen,
    setIsCartOpen,
  } = useCart()

  const [checkoutOpen, setCheckoutOpen] = useState(false)
  const [createdOrder, setCreatedOrder] = useState<Order | null>(null)
  const [vietQROpen, setVietQROpen] = useState(false)

  const freeShipThreshold = 200000
  const freeShipPercent = Math.min(100, Math.round((subtotal / freeShipThreshold) * 100))
  const freeShipRemaining = Math.max(0, freeShipThreshold - subtotal)

  function handleStartCheckout() {
    if (!session) {
      setIsCartOpen(false)
      navigate('/login?next=/menu')
      return
    }
    setCheckoutOpen(true)
  }

  function handleOrderSuccess(order: Order) {
    setCreatedOrder(order)
    setIsCartOpen(false)
    if (order.paymentMethod === 'VIETQR' && order.paymentInfo) {
      setVietQROpen(true)
    } else {
      navigate('/oder')
    }
  }

  return (
    <>
      <Drawer
        title={
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 18 }}>
            <ShoppingCartOutlined style={{ color: '#b3261e' }} />
            <span>Giỏ hàng của bạn ({totalCount})</span>
          </div>
        }
        placement="right"
        width={420}
        onClose={() => setIsCartOpen(false)}
        open={isCartOpen}
        footer={
          items.length > 0 ? (
            <div style={{ padding: '8px 0' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 6 }}>
                <Text type="secondary">Tạm tính:</Text>
                <Text strong>{subtotal.toLocaleString('vi-VN')} đ</Text>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 8 }}>
                <Text type="secondary">Phí giao hàng dự kiến:</Text>
                <Text>
                  {shippingFee === 0 ? (
                    <span style={{ color: '#2e7d32', fontWeight: 600 }}>Miễn phí</span>
                  ) : (
                    `${shippingFee.toLocaleString('vi-VN')} đ`
                  )}
                </Text>
              </div>
              <Divider style={{ margin: '8px 0' }} />
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', marginBottom: 16 }}>
                <Text strong style={{ fontSize: 16 }}>Tổng thanh toán:</Text>
                <Text strong style={{ fontSize: 20, color: '#b3261e' }}>
                  {totalAmount.toLocaleString('vi-VN')} đ
                </Text>
              </div>
              <Button
                type="primary"
                size="large"
                block
                style={{ background: '#b3261e', borderColor: '#b3261e', height: 46, fontWeight: 600 }}
                onClick={handleStartCheckout}
              >
                {session ? 'Tiến hành đặt hàng' : 'Đăng nhập để đặt hàng'}
              </Button>
            </div>
          ) : null
        }
      >
        {items.length === 0 ? (
          <div style={{ textAlign: 'center', padding: '60px 0' }}>
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description="Giỏ hàng của bạn đang trống"
            />
            <Button
              type="primary"
              style={{ marginTop: 16, background: '#b3261e', borderColor: '#b3261e' }}
              onClick={() => {
                setIsCartOpen(false)
                navigate('/menu')
              }}
            >
              Xem thực đơn ngay
            </Button>
          </div>
        ) : (
          <div>
            {/* Free shipping progress bar */}
            <div style={{ background: '#fcf8f5', padding: '10px 14px', borderRadius: 8, marginBottom: 16 }}>
              <div style={{ fontSize: 12, marginBottom: 4 }}>
                {freeShipRemaining > 0 ? (
                  <>Mua thêm <strong>{freeShipRemaining.toLocaleString('vi-VN')} đ</strong> để được <strong>miễn phí giao hàng</strong></>
                ) : (
                  <strong style={{ color: '#2e7d32' }}>🎉 Bạn đã đủ điều kiện được Miễn phí giao hàng!</strong>
                )}
              </div>
              <Progress
                percent={freeShipPercent}
                showInfo={false}
                strokeColor="#b3261e"
                size="small"
              />
            </div>

            {/* Items list */}
            <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
              {items.map((item) => (
                <div
                  key={`${item.productId}-${item.options || ''}`}
                  style={{
                    display: 'flex',
                    gap: 12,
                    paddingBottom: 12,
                    borderBottom: '1px solid #f0f0f0',
                  }}
                >
                  {item.imageUrl ? (
                    <img
                      src={item.imageUrl}
                      alt={item.name}
                      style={{ width: 64, height: 64, borderRadius: 8, objectFit: 'cover' }}
                    />
                  ) : (
                    <div
                      style={{
                        width: 64,
                        height: 64,
                        borderRadius: 8,
                        background: '#f0ede8',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        fontSize: 12,
                        color: '#999',
                      }}
                    >
                      3T Coffee
                    </div>
                  )}

                  <div style={{ flex: 1 }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
                      <strong style={{ fontSize: 14 }}>{item.name}</strong>
                      <Button
                        type="text"
                        danger
                        size="small"
                        icon={<DeleteOutlined />}
                        onClick={() => removeFromCart(item.productId)}
                      />
                    </div>

                    <div style={{ fontSize: 13, color: '#b3261e', fontWeight: 600, margin: '2px 0 6px' }}>
                      {item.price.toLocaleString('vi-VN')} đ
                    </div>

                    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                      <Button
                        size="small"
                        icon={<MinusOutlined />}
                        onClick={() => updateQuantity(item.productId, item.quantity - 1)}
                      />
                      <span style={{ minWidth: 24, textAlign: 'center', fontWeight: 600 }}>
                        {item.quantity}
                      </span>
                      <Button
                        size="small"
                        icon={<PlusOutlined />}
                        onClick={() => updateQuantity(item.productId, item.quantity + 1)}
                      />
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}
      </Drawer>

      <CheckoutModal
        open={checkoutOpen}
        onClose={() => setCheckoutOpen(false)}
        items={items}
        onOrderSuccess={handleOrderSuccess}
      />

      {createdOrder && (
        <VietQRModal
          open={vietQROpen}
          onClose={() => {
            setVietQROpen(false)
            navigate('/oder')
          }}
          paymentInfo={createdOrder.paymentInfo || null}
          orderId={createdOrder.id}
          orderCode={createdOrder.orderCode}
          amount={createdOrder.totalAmount}
          onPaymentSuccess={() => {
            notifyOrderCreated(createdOrder)
          }}
        />
      )}
    </>
  )
}
