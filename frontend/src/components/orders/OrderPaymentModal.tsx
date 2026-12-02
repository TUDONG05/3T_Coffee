import VietQRModal from '../VietQRModal'
import type { useOrderActions } from '../../hooks/useOrderActions'

export default function OrderPaymentModal({ actions }: { actions: ReturnType<typeof useOrderActions> }) {
  const order = actions.paymentOrder
  return order ? <VietQRModal key={order.id} open onClose={actions.closePayment}
    paymentInfo={order.paymentInfo || null} orderId={order.id} orderCode={order.orderCode}
    amount={order.totalAmount} onPaymentSuccess={actions.paymentSucceeded}/> : null
}
