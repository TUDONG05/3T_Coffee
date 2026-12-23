import { useEffect, useRef, useState } from 'react'
import { Alert, Button, Modal, QRCode, Result, Space, Spin, Tag, Typography, message } from 'antd'
import { ExportOutlined, QrcodeOutlined, ReloadOutlined, SyncOutlined } from '@ant-design/icons'
import { useAuth } from '../context/AuthContext'
import { ApiError } from '../services/api'
import {
  formatCountdown,
  isPaymentExpired,
  isSafeHttpsUrl,
  remainingSeconds,
  resolveQrSource,
  shouldPollPayment,
} from '../services/payment'
import type { Order, PaymentInfo, PaymentTransaction } from '../types'
import { Notice, getError } from './ui'

const { Text } = Typography

interface PaymentSyncApiResponse {
  paid: boolean
  status: string
  message: string
  transaction: PaymentTransaction
}

export interface VietQRModalProps {
  open: boolean
  onClose: () => void
  paymentInfo: PaymentInfo | null
  orderId?: number
  orderCode: string
  amount: number
  onPaymentSuccess?: () => void
  onOrderUpdated?: (order: Order) => void
}

function toPaymentInfo(tx: PaymentTransaction, fallback: PaymentInfo): PaymentInfo {
  return {
    transactionCode: tx.transactionCode || fallback.transactionCode,
    status: tx.status || fallback.status,
    qrCode: tx.qrCode ?? fallback.qrCode,
    checkoutUrl: tx.checkoutUrl ?? fallback.checkoutUrl,
    vietqrUrl: tx.vietqrUrl ?? fallback.vietqrUrl,
    bankName: tx.bankName ?? fallback.bankName,
    accountNo: tx.accountNo ?? fallback.accountNo,
    accountName: tx.accountName ?? fallback.accountName,
    transferContent: tx.transferContent ?? fallback.transferContent,
    expiredAt: tx.expiredAt ?? fallback.expiredAt,
  }
}

export default function VietQRModal({
  open,
  onClose,
  paymentInfo,
  orderId,
  orderCode,
  amount,
  onPaymentSuccess,
  onOrderUpdated,
}: VietQRModalProps) {
  const { api, getGeneration } = useAuth()
  const [livePayment, setLivePayment] = useState<PaymentInfo | null>(paymentInfo)
  const [checking, setChecking] = useState(false)
  const [refreshingQr, setRefreshingQr] = useState(false)
  const [error, setError] = useState('')
  const [secondsLeft, setSecondsLeft] = useState<number | null>(() =>
    remainingSeconds(paymentInfo?.expiredAt)
  )
  const notifiedSuccess = useRef(false)
  const onSuccessRef = useRef(onPaymentSuccess)
  onSuccessRef.current = onPaymentSuccess

  useEffect(() => {
    setLivePayment(paymentInfo)
    setError('')
    setSecondsLeft(remainingSeconds(paymentInfo?.expiredAt))
    notifiedSuccess.current = paymentInfo?.status === 'SUCCESS'
  }, [paymentInfo, open])

  // Notify callback once when payment transitions to SUCCESS
  useEffect(() => {
    if (livePayment?.status === 'SUCCESS' && !notifiedSuccess.current) {
      notifiedSuccess.current = true
      message.success('Thanh toán đơn hàng thành công!')
      onSuccessRef.current?.()
    }
  }, [livePayment?.status])

  // Countdown timer for expiredAt
  useEffect(() => {
    if (!open || !livePayment?.expiredAt || livePayment.status !== 'PENDING') return
    const updateTimer = () => {
      setSecondsLeft(remainingSeconds(livePayment.expiredAt))
    }
    updateTimer()
    const timer = window.setInterval(updateTimer, 1000)
    return () => window.clearInterval(timer)
  }, [open, livePayment?.expiredAt, livePayment?.status])

  const isExpired = livePayment?.status === 'EXPIRED'
    || (livePayment?.status === 'PENDING'
      && (secondsLeft !== null ? secondsLeft <= 0 : isPaymentExpired(livePayment?.expiredAt)))

  // Auto-poll payment status every 3 seconds while PENDING and unexpired
  useEffect(() => {
    if (!livePayment?.transactionCode) return
    if (isExpired || !shouldPollPayment(open, livePayment.status, livePayment.expiredAt)) return

    let cancelled = false
    const expectedGen = getGeneration()
    const txCode = livePayment.transactionCode

    const pollOnce = async () => {
      try {
        // Reconcile against payOS, not just the local DB: the webhook cannot reach
        // local/dev setups, and this also covers a delayed or missed webhook.
        const resp = await api.request<PaymentSyncApiResponse>(
          `/payments/transaction/${encodeURIComponent(txCode)}/sync`,
          { method: 'POST' }
        )
        if (cancelled || expectedGen !== getGeneration()) return
        setLivePayment((prev) => (prev ? toPaymentInfo(resp.transaction, prev) : prev))
      } catch {
        // Silent background poll; user has manual Sync button for explicit feedback
      }
    }

    const interval = window.setInterval(() => {
      void pollOnce()
    }, 3000)

    return () => {
      cancelled = true
      window.clearInterval(interval)
    }
  }, [open, isExpired, livePayment?.transactionCode, livePayment?.status, livePayment?.expiredAt, api, getGeneration])

  if (!livePayment) return null

  const isAlreadyPaid = livePayment.status === 'SUCCESS'
  const isCancelled = livePayment.status === 'CANCELLED'
  const isPaidAfterCancel = livePayment.status === 'PAID_AFTER_CANCEL'
  const qrSource = resolveQrSource(livePayment)
  const safeCheckoutUrl = isSafeHttpsUrl(livePayment.checkoutUrl) ? livePayment.checkoutUrl : null

  async function handleSyncNow() {
    if (!livePayment?.transactionCode || checking) return
    setChecking(true)
    setError('')
    try {
      const resp = await api.request<PaymentSyncApiResponse>(
        `/payments/transaction/${encodeURIComponent(livePayment.transactionCode)}/sync`,
        { method: 'POST' }
      )
      setLivePayment((prev) => (prev ? toPaymentInfo(resp.transaction, prev) : prev))
      if (!resp.paid) {
        message.info(resp.message || 'Hệ thống chưa ghi nhận giao dịch chuyển khoản. Vui lòng chờ thêm vài giây.')
      }
    } catch (err) {
      setError(getError(err))
    } finally {
      setChecking(false)
    }
  }

  async function handleRefreshQr() {
    if (!orderId || refreshingQr) return
    setRefreshingQr(true)
    setError('')
    try {
      const refreshedOrder = await api.request<Order>(`/orders/${orderId}/payment/refresh`, {
        method: 'POST',
      })
      if (refreshedOrder.paymentInfo) {
        setLivePayment(refreshedOrder.paymentInfo)
        setSecondsLeft(remainingSeconds(refreshedOrder.paymentInfo.expiredAt))
        onOrderUpdated?.(refreshedOrder)
        message.success('Đã tạo mã VietQR mới.')
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 409) {
        await handleSyncNow()
        return
      }
      setError(getError(err))
    } finally {
      setRefreshingQr(false)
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
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 18, color: 'var(--espresso)' }}>
          <QrcodeOutlined />
          <span>Thanh toán chuyển khoản VietQR (payOS)</span>
        </div>
      }
    >
      {isAlreadyPaid ? (
        <Result
          status="success"
          title="Thanh toán thành công!"
          subTitle={`Đơn hàng ${orderCode} đã được thanh toán qua VietQR. 3T Coffee đang chuẩn bị món cho bạn.`}
          extra={[
            <Button type="primary" key="close" onClick={onClose} style={{ background: 'var(--coffee)', borderColor: 'var(--coffee)' }}>
              Đóng cửa sổ
            </Button>,
          ]}
        />
      ) : isPaidAfterCancel ? (
        <Result
          status="warning"
          title="Giao dịch đến sau khi đơn đã hủy"
          subTitle={`Hệ thống ghi nhận khoản chuyển cho ${orderCode} sau khi đơn đã hủy hoặc hết hạn. Vui lòng liên hệ 3T Coffee để được hỗ trợ hoàn tiền.`}
          extra={[
            <Button key="close" onClick={onClose}>
              Đóng cửa sổ
            </Button>,
          ]}
        />
      ) : (
        <div style={{ padding: '8px 0' }}>
          {isCancelled ? (
            <Alert
              type="error"
              showIcon
              message="Mã thanh toán này đã bị hủy cùng với đơn hàng."
              style={{ marginBottom: 16 }}
            />
          ) : isExpired ? (
            <Alert
              type="warning"
              showIcon
              message="Mã VietQR đã hết hiệu lực. Vui lòng tạo lại mã mới để tiếp tục thanh toán."
              style={{ marginBottom: 16 }}
            />
          ) : (
            <Alert
              type="info"
              showIcon
              message="Mở ứng dụng ngân hàng bất kỳ và quét mã QR bên dưới. Trạng thái sẽ tự động cập nhật ngay khi tiền về."
              style={{ marginBottom: 16 }}
            />
          )}

          {error && (
            <Notice>{error}</Notice>
          )}

          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', marginBottom: 20 }}>
            {!isExpired && !isCancelled && qrSource ? (
              <div
                style={{
                  padding: 14,
                  background: '#ffffff',
                  border: '1px solid #e0dedb',
                  borderRadius: 12,
                  boxShadow: '0 4px 12px rgba(0,0,0,0.06)',
                  marginBottom: 12,
                }}
              >
                {qrSource.kind === 'emv' ? (
                  <QRCode value={qrSource.value} size={240} bgColor="#ffffff" bordered={false} />
                ) : (
                  <img
                    src={qrSource.value}
                    alt="VietQR Code"
                    style={{ width: 240, height: 'auto', display: 'block', borderRadius: 8 }}
                  />
                )}
              </div>
            ) : !isExpired && !isCancelled ? (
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
            ) : null}

            <div style={{ fontSize: 24, fontWeight: 700, color: 'var(--espresso)', marginTop: 4, fontVariantNumeric: 'tabular-nums' }}>
              {amount.toLocaleString('vi-VN')} đ
            </div>
            <Space size={8} style={{ marginTop: 4 }}>
              <Text type="secondary">Mã đơn hàng: <strong>{orderCode}</strong></Text>
              {secondsLeft !== null && livePayment.status === 'PENDING' && (
                <Tag color={secondsLeft <= 60 ? 'red' : 'orange'}>
                  {secondsLeft > 0 ? `Còn ${formatCountdown(secondsLeft)}` : 'Hết hạn'}
                </Tag>
              )}
            </Space>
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
            {livePayment.bankName && (
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 10 }}>
                <Text type="secondary">Ngân hàng:</Text>
                <Text strong>{livePayment.bankName}</Text>
              </div>
            )}

            {livePayment.accountNo && (
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
                <Text type="secondary">Số tài khoản:</Text>
                <Text copyable={{ text: livePayment.accountNo }} strong style={{ fontSize: 16, color: '#1a1a1a' }}>
                  {livePayment.accountNo}
                </Text>
              </div>
            )}

            {livePayment.accountName && (
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 10 }}>
                <Text type="secondary">Chủ tài khoản:</Text>
                <Text strong>{livePayment.accountName}</Text>
              </div>
            )}

            {livePayment.transferContent && (
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <Text type="secondary">Nội dung chuyển khoản:</Text>
                <Text copyable={{ text: livePayment.transferContent }} strong style={{ color: '#b3261e', fontSize: 15 }}>
                  {livePayment.transferContent}
                </Text>
              </div>
            )}
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            {isExpired && orderId ? (
              <Button
                type="primary"
                size="large"
                icon={<ReloadOutlined />}
                loading={refreshingQr}
                onClick={handleRefreshQr}
                style={{ background: 'var(--coffee)', borderColor: 'var(--coffee)', height: 46, fontWeight: 600 }}
              >
                Tạo lại mã QR mới
              </Button>
            ) : !isCancelled ? (
              <Button
                type="primary"
                size="large"
                icon={<SyncOutlined spin={checking} />}
                loading={checking}
                onClick={handleSyncNow}
                style={{ background: 'var(--coffee)', borderColor: 'var(--coffee)', height: 46, fontWeight: 600 }}
              >
                Tôi đã chuyển khoản — Kiểm tra ngay
              </Button>
            ) : null}

            {!isExpired && !isCancelled && safeCheckoutUrl && (
              <Button
                href={safeCheckoutUrl}
                target="_blank"
                rel="noopener noreferrer"
                icon={<ExportOutlined />}
                block
              >
                Mở trang thanh toán payOS
              </Button>
            )}

            <p style={{ margin: '4px 0 0', fontSize: 12, color: '#888', textAlign: 'center' }}>
              Hệ thống tự động kiểm tra trạng thái thanh toán mỗi 3 giây.
            </p>
          </div>
        </div>
      )}
    </Modal>
  )
}
