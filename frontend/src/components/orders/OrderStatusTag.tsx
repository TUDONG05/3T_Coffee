import { Tag } from 'antd'
import { ORDER_STATUSES, PAYMENT_STATUSES } from '../../services/orders'

export default function OrderStatusTag({ status, payment = false }: { status: string, payment?: boolean }) {
  const info = payment ? PAYMENT_STATUSES[status] : ORDER_STATUSES.find(value => value.value === status)
  return <Tag color={info?.color ?? 'default'}>{info?.label ?? 'Chưa xác định'}</Tag>
}
