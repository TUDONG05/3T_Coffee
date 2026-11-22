import { Steps } from 'antd'
import { CloseCircleOutlined } from '@ant-design/icons'
import type { Order } from '../../types'
import { orderProgress } from '../../services/orderTracking'

export default function OrderTracking({ order }: { order: Order }) {
  const progress = orderProgress(order.status)
  return <section className="order-tracking" aria-labelledby="order-tracking-title">
    <div className="order-tracking-heading">
      <h2 id="order-tracking-title">Theo dõi đơn hàng</h2>
    </div>
    <div aria-live="polite">
      {progress.cancelled ? <p className="order-tracking-cancelled"><CloseCircleOutlined/> Đơn hàng đã hủy</p>
        : progress.current < 0 ? <p>Chưa xác định trạng thái đơn hàng.</p>
        : <Steps size="small" current={progress.current}
          status={order.status === 'COMPLETED' ? 'finish' : 'process'}
          items={progress.stages.map(stage => ({ title: stage.label }))}/>}
    </div>
  </section>
}
