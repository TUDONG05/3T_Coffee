import { Button, Card, Collapse, Popconfirm } from 'antd'
import { QrcodeOutlined } from '@ant-design/icons'
import type { Order } from '../../types'
import { canCancelOrder, canPayOrder, formatOrderDate, formatOrderMoney } from '../../services/orders'
import OrderStatusTag from './OrderStatusTag'
import OrderProductImage from './OrderProductImage'
import { Link } from '../navigation'
import { orderDetailPath } from '../../services/orderNavigation'

export default function OrderHistoryCard({ order, onPay, paymentLoading, paymentDisabled, onCancel, cancelling, expanded = false }: {
  order: Order, onPay: (order: Order) => void, paymentLoading: boolean, paymentDisabled: boolean,
  onCancel: (order: Order) => Promise<void>, cancelling: boolean,
  expanded?: boolean,
}) {
  return <Card className="order-history-card">
    <div className="order-history-card-heading">
      <div>
        <div className="order-history-identifiers"><h2>{order.orderCode}</h2><OrderStatusTag status={order.status}/><OrderStatusTag status={order.paymentStatus} payment/></div>
        <p className="order-history-date">Đặt lúc: <time dateTime={order.createdAt}>{formatOrderDate(order.createdAt)}</time></p>
      </div>
      <div className="order-history-amount"><strong>{formatOrderMoney(order.totalAmount)}</strong><span>{order.paymentMethod === 'VIETQR' ? 'Chuyển khoản VietQR' : order.paymentMethod === 'COD' ? 'Tiền mặt khi nhận hàng' : 'Phương thức khác'}</span></div>
    </div>
    <div className="order-history-delivery">
      <p><strong>Người nhận:</strong> {order.customerName} · {order.customerPhone}</p>
      <p><strong>Địa chỉ:</strong> {order.shippingAddress}</p>
      {order.notes && <p><strong>Ghi chú:</strong> {order.notes}</p>}
    </div>
    <Collapse ghost size="small" defaultActiveKey={expanded ? ['items'] : []} items={[{
      key: 'items',
      label: `Các món đã đặt (${order.items.reduce((sum, item) => sum + item.quantity, 0)} món)`,
      children: <>
        <ul className="order-history-items">{order.items.map(item => <li key={item.id}>
          <div className="order-history-product">
            <OrderProductImage key={item.productImage} src={item.productImage} name={item.productName}/>
            <div><strong>{item.productName} × {item.quantity}</strong><span>Đơn giá: {formatOrderMoney(item.unitPrice)}</span>{item.options && <span>{item.options}</span>}{order.status === 'COMPLETED' && <Link className="order-review-link" href={`/products/${item.productId}?review=1`}>Đánh giá món này</Link>}</div>
          </div>
          <strong>{formatOrderMoney(item.subtotal)}</strong>
        </li>)}</ul>
        <dl className="order-history-totals"><div><dt>Tiền hàng</dt><dd>{formatOrderMoney(order.subtotal)}</dd></div><div><dt>Phí vận chuyển</dt><dd>{order.shippingFee === 0 ? 'Miễn phí' : formatOrderMoney(order.shippingFee)}</dd></div><div><dt>Tổng cộng</dt><dd>{formatOrderMoney(order.totalAmount)}</dd></div></dl>
      </>,
    }]}/>
    {(!expanded || canPayOrder(order) || canCancelOrder(order)) && <div className="order-history-payment">
      {!expanded && <Link className="order-history-detail-link" href={orderDetailPath(order.id)}>Xem chi tiết →</Link>}
      {canCancelOrder(order) && <Popconfirm title="Hủy đơn hàng?" description={`Bạn muốn hủy đơn ${order.orderCode}?`}
        okText="Hủy đơn" cancelText="Giữ đơn" okButtonProps={{ danger: true, loading: cancelling }}
        disabled={paymentDisabled} onConfirm={() => onCancel(order)}>
        <Button danger loading={cancelling} disabled={paymentDisabled}>Hủy đơn hàng</Button>
      </Popconfirm>}
      {canPayOrder(order) && <Button type="primary" icon={<QrcodeOutlined/>} loading={paymentLoading} disabled={paymentDisabled} onClick={() => onPay(order)}>Thanh toán VietQR</Button>}
    </div>}
  </Card>
}
