import { useEffect, useRef, useState } from 'react'
import {
  Alert,
  Button,
  Divider,
  Form,
  Input,
  Modal,
  Radio,
  Space,
  Typography,
} from 'antd'
import {
  CreditCardOutlined,
  DollarCircleOutlined,
  EnvironmentOutlined,
  PhoneOutlined,
  ShoppingOutlined,
  UserOutlined,
} from '@ant-design/icons'
import { useAuth } from '../context/AuthContext'
import { useCart } from '../context/CartContext'
import type { CartItem, Order } from '../types'
import { getError } from './ui'
import { notifyOrderCreated } from '../services/orders'
import { prepareCheckoutSubmission } from '../services/checkout'
import type { CheckoutSubmission } from '../services/checkout'
import { ApiError } from '../services/api'

const { Text, Title } = Typography

export interface CheckoutModalProps {
  open: boolean
  onClose: () => void
  items: CartItem[]
  onOrderSuccess: (order: Order) => void
  inline?: boolean
}

export default function CheckoutModal({
  open,
  onClose,
  items,
  onOrderSuccess,
  inline = false,
}: CheckoutModalProps) {
  const { session, api, getGeneration } = useAuth()
  const { consumeOrder, refreshCart } = useCart()
  const [form] = Form.useForm()
  const [submitting, setSubmitting] = useState(false)
  const submittingRef = useRef(false)
  const completedRef = useRef(false)
  const [error, setError] = useState('')

  // Pre-fill user data when modal opens
  useEffect(() => {
    if (open && session?.user) {
      completedRef.current = false
      setError('')
      form.setFieldsValue({
        customerName: session.user.fullName || '',
        customerPhone: session.user.phone || '',
        shippingAddress: session.user.deliveryAddress || '',
        notes: '',
        paymentMethod: 'VIETQR',
      })
    }
  }, [open, session?.user.id, form])

  const subtotal = items.reduce((sum, item) => sum + item.price * item.quantity, 0)
  const shippingFee = items.length === 0 || subtotal >= 200000 ? 0 : 15000
  const totalAmount = subtotal + shippingFee

  async function handleSubmit(values: {
    customerName: string
    customerPhone: string
    shippingAddress: string
    notes?: string
    paymentMethod: string
  }) {
    if (submittingRef.current || completedRef.current) return
    if (!session) { setError('Vui lòng đăng nhập để đặt hàng.'); return }
    if (!items.length) {
      setError('Giỏ hàng đang trống.')
      return
    }
    const generation = getGeneration()

    submittingRef.current = true
    setSubmitting(true)
    setError('')
    let submission: CheckoutSubmission | undefined

    try {
      const latest = await refreshCart()
      for (const item of items) {
        const current = latest.find(value => value.id === item.id)
        if (!current || current.available === false || current.quantity !== item.quantity || current.price !== item.price) {
          throw new Error('Sản phẩm, giá hoặc số lượng đã thay đổi. Vui lòng kiểm tra giỏ hàng và xác nhận lại.')
        }
      }
      const orderPayload = {
        customerName: values.customerName.trim(),
        customerPhone: values.customerPhone.trim(),
        shippingAddress: values.shippingAddress.trim(),
        notes: values.notes ? values.notes.trim() : undefined,
        paymentMethod: values.paymentMethod,
        items: items.map((i) => ({
          productId: i.productId,
          productName: i.name,
          productImage: i.imageUrl,
          categoryName: i.categoryName,
          unitPrice: i.price,
          quantity: i.quantity,
          options: i.options || undefined,
        })),
      }

      submission = await prepareCheckoutSubmission(session.user.id, orderPayload)
      if (getGeneration() !== generation) throw new Error('Phiên đăng nhập đã thay đổi. Vui lòng kiểm tra lại giỏ hàng.')
      const order = await api.request<Order>('/orders', {
        method: 'POST',
        body: orderPayload,
        idempotencyKey: submission.key,
      })

      completedRef.current = true
      submission.complete()
      notifyOrderCreated(order)
      await consumeOrder(order.id)
      onClose()
      onOrderSuccess(order)
    } catch (err) {
      // A definite rejection permits a corrected attempt; uncertain/network failures reuse the key.
      if (err instanceof ApiError && err.status >= 400 && err.status < 500) submission?.complete()
      setError(getError(err))
    } finally {
      submittingRef.current = false
      setSubmitting(false)
    }
  }

  const content = (
    <>
      {error && (
        <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />
      )}

      <Form
        form={form}
        layout="vertical"
        onFinish={handleSubmit}
        initialValues={{ paymentMethod: 'VIETQR' }}
      >
        <div style={{ maxHeight: 220, overflowY: 'auto', marginBottom: 16, paddingRight: 6 }}>
          <Text strong style={{ fontSize: 14, color: '#555', display: 'block', marginBottom: 8 }}>
            Danh sách món ({items.reduce((s, i) => s + i.quantity, 0)} món)
          </Text>
          {items.map((item) => (
            <div
              key={`${item.productId}-${item.options || ''}`}
              style={{
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
                padding: '8px 0',
                borderBottom: '1px solid #f0f0f0',
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                {item.imageUrl ? (
                  <img
                    src={item.imageUrl}
                    alt={item.name}
                    style={{ width: 44, height: 44, borderRadius: 8, objectFit: 'cover' }}
                  />
                ) : (
                  <div
                    style={{
                      width: 44,
                      height: 44,
                      borderRadius: 8,
                      background: '#eee',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      fontSize: 11,
                      color: '#888',
                    }}
                  >
                    3T
                  </div>
                )}
                <div>
                  <div style={{ fontWeight: 600 }}>{item.name}</div>
                  <div style={{ fontSize: 12, color: '#888' }}>
                    {item.price.toLocaleString('vi-VN')} đ × {item.quantity}
                    {item.options ? ` (${item.options})` : ''}
                  </div>
                </div>
              </div>
              <div style={{ fontWeight: 600, color: '#1a1a1a' }}>
                {(item.price * item.quantity).toLocaleString('vi-VN')} đ
              </div>
            </div>
          ))}
        </div>

        <div style={{ background: '#fdfbf9', padding: '12px 16px', borderRadius: 8, marginBottom: 16 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 6 }}>
            <Text type="secondary">Tạm tính:</Text>
            <Text>{subtotal.toLocaleString('vi-VN')} đ</Text>
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 6 }}>
            <Text type="secondary">Phí giao hàng:</Text>
            <Text>{shippingFee === 0 ? <span style={{ color: '#2e7d32' }}>Miễn phí (Đơn &gt; 200k)</span> : `${shippingFee.toLocaleString('vi-VN')} đ`}</Text>
          </div>
          <Divider style={{ margin: '8px 0' }} />
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline' }}>
            <Text strong style={{ fontSize: 15 }}>Tổng cộng thanh toán:</Text>
            <Text strong style={{ fontSize: 20, color: '#b3261e' }}>
              {totalAmount.toLocaleString('vi-VN')} đ
            </Text>
          </div>
        </div>

        <Title level={5} style={{ marginTop: 0, marginBottom: 12 }}>Thông tin giao nhận</Title>

        <Form.Item
          label="Họ và tên người nhận"
          name="customerName"
          rules={[{ required: true, message: 'Vui lòng nhập họ tên người nhận' }]}
        >
          <Input prefix={<UserOutlined style={{ color: '#aaa' }} />} placeholder="Ví dụ: Nguyễn Văn A" />
        </Form.Item>

        <Form.Item
          label="Số điện thoại nhận hàng"
          name="customerPhone"
          rules={[
            { required: true, message: 'Vui lòng nhập số điện thoại' },
            { pattern: /^[0-9]{9,15}$/, message: 'Số điện thoại phải gồm 9-15 chữ số' },
          ]}
        >
          <Input inputMode="numeric" maxLength={15} prefix={<PhoneOutlined style={{ color: '#aaa' }} />} placeholder="Ví dụ: 0987654321" />
        </Form.Item>

        <Form.Item
          label="Địa chỉ giao hàng chi tiết"
          name="shippingAddress"
          rules={[{ required: true, message: 'Vui lòng nhập địa chỉ nhận hàng' }]}
        >
          <Input prefix={<EnvironmentOutlined style={{ color: '#aaa' }} />} placeholder="Số nhà, tên đường, phường/xã, quận/huyện, tỉnh/thành" />
        </Form.Item>

        <Form.Item label="Ghi chú đơn hàng (không bắt buộc)" name="notes">
          <Input.TextArea rows={2} placeholder="Ví dụ: Giao giờ hành chính, mang túi giấy, gọi trước khi đến…" />
        </Form.Item>

        <Title level={5} style={{ marginBottom: 12 }}>Phương thức thanh toán</Title>

        <Form.Item name="paymentMethod" rules={[{ required: true }]}>
          <Radio.Group style={{ width: '100%' }}>
            <Space direction="vertical" style={{ width: '100%' }}>
              <Radio value="VIETQR" style={{ width: '100%', padding: '10px 14px', border: '1px solid #e8e8e8', borderRadius: 8 }}>
                <Space>
                  <CreditCardOutlined style={{ fontSize: 18, color: '#1677ff' }} />
                  <div>
                    <div style={{ fontWeight: 600 }}>Chuyển khoản VietQR (Khuyên dùng)</div>
                    <div style={{ fontSize: 12, color: '#888' }}>Quét mã QR qua mọi ứng dụng ngân hàng, xác nhận tức thì</div>
                  </div>
                </Space>
              </Radio>

              <Radio value="COD" style={{ width: '100%', padding: '10px 14px', border: '1px solid #e8e8e8', borderRadius: 8 }}>
                <Space>
                  <DollarCircleOutlined style={{ fontSize: 18, color: '#52c41a' }} />
                  <div>
                    <div style={{ fontWeight: 600 }}>Thanh toán tiền mặt khi nhận hàng (COD)</div>
                    <div style={{ fontSize: 12, color: '#888' }}>Thanh toán cho nhân viên giao hàng khi nhận đồ uống</div>
                  </div>
                </Space>
              </Radio>
            </Space>
          </Radio.Group>
        </Form.Item>

        <div style={{ display: 'flex', flexWrap: 'wrap', justifyContent: 'flex-end', gap: 12, marginTop: 20 }}>
          <Button onClick={onClose} disabled={submitting}>{inline ? 'Quay lại chat' : 'Hủy bỏ'}</Button>
          <Button
            type="primary"
            htmlType="submit"
            loading={submitting}
            style={{ background: '#b3261e', borderColor: '#b3261e', minWidth: 160 }}
          >
            Xác nhận đặt hàng
          </Button>
        </div>
      </Form>
    </>
  )

  if (inline) return open ? content : null

  return (
    <Modal
      open={open}
      onCancel={() => { if (!submittingRef.current) onClose() }}
      closable={!submitting}
      keyboard={!submitting}
      mask={{ closable: !submitting }}
      footer={null}
      width={680}
      centered
      destroyOnHidden
      title={
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 18, color: '#b3261e' }}>
          <ShoppingOutlined />
          <span>Xác nhận thông tin đặt hàng</span>
        </div>
      }
    >
      {content}
    </Modal>
  )
}
