import { useState } from 'react'
import { Alert, Button, message, Modal, Result, Space, Spin, Typography } from 'antd'
import { CheckCircleFilled, QrcodeOutlined } from '@ant-design/icons'
import { useAuth } from '../context/AuthContext'
import type { PaymentInfo } from '../types'
import { getError } from './ui'

const { Text } = Typography

export interface VietQRModalProps {
  open: boolean
  onClose: () => void
  paymentInfo: PaymentInfo | null
  orderCode: string
  amount: number
  onPaymentSuccess?: () => void
}

export default function VietQRModal({
  open,
  onClose,
  paymentInfo,
  orderCode,
  amount,
  onPaymentSuccess,
}: VietQRModalProps) {
  const { api } = useAuth()
  const [confirming, setConfirming] = useState(false)
  const [isSuccess, setIsSuccess] = useState(false)
  const [error, setError] = useState('')

  if (!paymentInfo) return null

  const isAlreadyPaid = paymentInfo.status === 'SUCCESS' || isSuccess

  async function handleConfirmMock() {
    if (!paymentInfo?.transactionCode) return
    setConfirming(true)
    setError('')
    try {
      await api.request(`/payments/${paymentInfo.transactionCode}/confirm-mock`, {
        method: 'POST',
      })
      setIsSuccess(true)
      message.success('Thanh toán đơn hàng thành công!')
      if (onPaymentSuccess) {
        onPaymentSuccess()
      }
    } catch (err) {
      setError(getError(err))
    } finally {
      setConfirming(false)
    }
  }

  return (
    <Modal
      open={open}
      onCancel={onClose}
      footer={null}
      width={560}
      centered
      destroyOnHidden
      title={
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 18, color: '#b3261e' }}>
          <QrcodeOutlined />
          <span>Thanh toán chuyển khoản VietQR</span>
        </div>
      }
    >
      {isAlreadyPaid ? (
        <Result
          status="success"
          title="Thanh toán thành công!"
          subTitle={`Đơn hàng ${orderCode} đã được thanh toán. 3T Coffee đang chuẩn bị món cho bạn.`}
          extra={[
            <Button type="primary" key="close" onClick={onClose} style={{ background: '#b3261e', borderColor: '#b3261e' }}>
              Đóng cửa sổ
            </Button>,
          ]}
        />
      ) : (
        <div style={{ padding: '8px 0' }}>
          <Alert
            type="info"
            showIcon
            message="Quét mã QR bằng ứng dụng ngân hàng bất kỳ để hoàn tất thanh toán tức thì."
            style={{ marginBottom: 16 }}
          />

          {error && (
            <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />
          )}

          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', marginBottom: 20 }}>
            {paymentInfo.vietqrUrl ? (
              <div
                style={{
                  padding: 12,
                  background: '#fff',
                  border: '1px solid #e0dedb',
                  borderRadius: 12,
                  boxShadow: '0 4px 12px rgba(0,0,0,0.06)',
                  marginBottom: 12,
                }}
              >
                <img
                  src={paymentInfo.vietqrUrl}
                  alt="VietQR Code"
                  style={{ width: 260, height: 'auto', display: 'block', borderRadius: 8 }}
                />
              </div>
            ) : (
              <div
                style={{
                  width: 240,
                  height: 240,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  background: '#f5f5f5',
                  borderRadius: 12,
                  marginBottom: 12,
                }}
              >
                <Spin tip="Đang tải mã VietQR…" />
              </div>
            )}

            <div style={{ fontSize: 24, fontWeight: 700, color: '#b3261e', marginTop: 4 }}>
              {amount.toLocaleString('vi-VN')} đ
            </div>
            <Text type="secondary">Mã đơn hàng: <strong>{orderCode}</strong></Text>
          </div>

          <div
            style={{
              background: '#fbf8f5',
              border: '1px solid #ebd9c8',
              borderRadius: 10,
              padding: 16,
              marginBottom: 20,
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 10 }}>
              <Text type="secondary">Ngân hàng:</Text>
              <Text strong>{paymentInfo.bankName || 'MB Bank (Quân Đội)'}</Text>
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
              <Text type="secondary">Số tài khoản:</Text>
              <Space>
                <Text copyable={{ text: paymentInfo.accountNo || '0388888888' }} strong style={{ fontSize: 16, color: '#1a1a1a' }}>
                  {paymentInfo.accountNo || '0388888888'}
                </Text>
              </Space>
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 10 }}>
              <Text type="secondary">Chủ tài khoản:</Text>
              <Text strong>{paymentInfo.accountName || 'CONG TY 3T COFFEE'}</Text>
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <Text type="secondary">Nội dung chuyển khoản:</Text>
              <Space>
                <Text copyable={{ text: paymentInfo.transferContent || `3T ${orderCode}` }} strong style={{ color: '#b3261e', fontSize: 15 }}>
                  {paymentInfo.transferContent || `3T ${orderCode}`}
                </Text>
              </Space>
            </div>
          </div>

          <div style={{ textAlign: 'center' }}>
            <Button
              type="primary"
              size="large"
              icon={<CheckCircleFilled />}
              loading={confirming}
              onClick={handleConfirmMock}
              style={{
                background: '#2e7d32',
                borderColor: '#2e7d32',
                width: '100%',
                height: 46,
                fontWeight: 600,
              }}
            >
              Tôi đã chuyển khoản thành công (Mô phỏng VietQR)
            </Button>
            <p style={{ marginTop: 8, fontSize: 13, color: '#888' }}>
              Hệ thống sandbox tự động nhận diện và cập nhật trạng thái đơn hàng.
            </p>
          </div>
        </div>
      )}
    </Modal>
  )
}
