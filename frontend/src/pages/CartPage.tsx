import { useState } from 'react'
import { Button, Checkbox, Empty, Tooltip } from 'antd'
import { ArrowLeftOutlined, ArrowRightOutlined, DeleteOutlined, EnvironmentOutlined, InfoCircleOutlined, MinusOutlined, PlusOutlined } from '@ant-design/icons'
import { Link, navigate } from '../components/navigation'
import CheckoutModal from '../components/CheckoutModal'
import VietQRModal from '../components/VietQRModal'
import { useAuth } from '../context/AuthContext'
import { useCart } from '../context/CartContext'
import type { Order } from '../types'
import { cartItemKey, selectedCartSummary } from '../services/cart'
import './cart.css'

const money = (value: number) => `${value.toLocaleString('vi-VN')} đ`

function CartImage({ src, name }: { src: string | null, name: string }) {
  const [failed, setFailed] = useState(false)
  return src && !failed
    ? <img className="cart-product-image" src={src} alt={name} onError={() => setFailed(true)}/>
    : <span className="cart-product-image cart-image-placeholder">3T Coffee</span>
}

export default function CartPage() {
  const { session } = useAuth()
  const { items, updateQuantity, removeFromCart } = useCart()
  const [unchecked, setUnchecked] = useState<Set<string>>(() => new Set())
  const [checkoutOpen, setCheckoutOpen] = useState(false)
  const [createdOrder, setCreatedOrder] = useState<Order | null>(null)
  const { selectedItems, subtotal, shippingFee, totalAmount, productCount } = selectedCartSummary(items, unchecked)
  const allSelected = items.length > 0 && selectedItems.length === items.length

  function toggleItem(key: string, checked: boolean) {
    setUnchecked(previous => {
      const next = new Set(previous)
      if (checked) next.delete(key)
      else next.add(key)
      return next
    })
  }

  function startCheckout() {
    if (!selectedItems.length) return
    if (!session) {
      navigate('/login?next=/cart')
      return
    }
    setCheckoutOpen(true)
  }

  function orderSuccess(order: Order) {
    if (order.paymentMethod === 'VIETQR' && order.paymentInfo) setCreatedOrder(order)
    else navigate('/account/orders')
  }

  return <main id="main-content" className="cart-page">
    <header className="cart-heading">
      <h1 id="page-title" tabIndex={-1}>Giỏ hàng</h1>
      <p>Kiểm tra và quản lý các sản phẩm trong giỏ hàng của bạn.</p>
    </header>
    {items.length === 0 ? <div className="cart-empty">
      <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Giỏ hàng của bạn đang trống"/>
      <Link href="/menu" className="cart-continue"><ArrowLeftOutlined/> Tiếp tục mua sắm</Link>
    </div> : <>
      <div className="cart-layout">
        <section className="cart-products" aria-label="Sản phẩm trong giỏ hàng">
          <div className="cart-selection-bar"><Checkbox checked={allSelected} indeterminate={selectedItems.length > 0 && !allSelected} onChange={event => setUnchecked(event.target.checked ? new Set() : new Set(items.map(cartItemKey)))}>Chọn tất cả</Checkbox><span>Đã chọn {productCount} sản phẩm</span></div>
          <div className="cart-table-scroll" tabIndex={0} role="region" aria-label="Danh sách sản phẩm, cuộn để xem thêm">
          <div className="cart-table-heading" aria-hidden="true"><span/><span>Sản phẩm</span><span>Đơn giá</span><span>Số lượng</span><span>Thành tiền</span><span/></div>
          <ul className="cart-items">
            {items.map(item => <li className="cart-row" key={cartItemKey(item)}>
              <Checkbox className="cart-item-check" checked={!unchecked.has(cartItemKey(item))} aria-label={`Chọn ${item.name}${item.options ? ` (${item.options})` : ''}`} onChange={event => toggleItem(cartItemKey(item), event.target.checked)}/>
              <div className="cart-product">
                <Link href={`/products/${item.productId}`} tabIndex={-1} aria-hidden="true"><CartImage src={item.imageUrl} name={item.name}/></Link>
                <div><Link href={`/products/${item.productId}`} className="cart-product-name">{item.name}</Link>
                  <p>{item.categoryName}</p>{item.options && <p className="cart-product-note">{item.options}</p>}
                </div>
              </div>
              <div className="cart-unit-price"><span className="cart-mobile-label">Đơn giá</span>{money(item.price)}</div>
              <div className="cart-quantity">
                <Button type="text" size="small" icon={<MinusOutlined/>} aria-label={`Giảm số lượng ${item.name}`} disabled={item.quantity <= 1} onClick={() => updateQuantity(item.productId, item.quantity - 1, item.options)}/>
                <span aria-live="polite" aria-label={`Số lượng ${item.name}`}>{item.quantity}</span>
                <Button type="text" size="small" icon={<PlusOutlined/>} aria-label={`Tăng số lượng ${item.name}`} disabled={item.quantity >= 99} onClick={() => updateQuantity(item.productId, item.quantity + 1, item.options)}/>
              </div>
              <div className="cart-line-total"><span className="cart-mobile-label">Thành tiền</span>{money(item.price * item.quantity)}</div>
              <Button className="cart-remove" type="text" icon={<DeleteOutlined/>} aria-label={`Xóa ${item.name}${item.options ? ` (${item.options})` : ''}`} onClick={() => { removeFromCart(item.productId, item.options); toggleItem(cartItemKey(item), true) }}/>
            </li>)}
          </ul>
          </div>
        </section>
        <div className="cart-order-column">
        <aside className="cart-summary" aria-labelledby="cart-summary-title">
          <h2 id="cart-summary-title">Đơn hàng</h2>
          <dl>
            <div><dt>Tiền hàng ({productCount} sản phẩm)</dt><dd>{money(subtotal)}</dd></div>
            <div><dt>Phí vận chuyển <Tooltip title="Phí giao hàng 15.000 đ. Miễn phí cho đơn từ 200.000 đ."><InfoCircleOutlined tabIndex={0} aria-label="Thông tin phí vận chuyển"/></Tooltip></dt><dd>{shippingFee === 0 ? 'Miễn phí' : money(shippingFee)}</dd></div>
            <div className="cart-delivery-details">
              <dt><EnvironmentOutlined/> Giao đến <Link href={session ? '/account' : '/login?next=/cart'}>{session ? 'Cập nhật' : 'Đăng nhập'}</Link></dt>
              <dd>
                {session ? <>
                  <strong>{session.user.fullName}</strong>
                  {session.user.phone && <span>{session.user.phone}</span>}
                  <p>{session.user.deliveryAddress?.trim() || 'Chưa có địa chỉ nhận hàng.'}</p>
                  <small>Bạn có thể thay đổi thông tin khi đặt hàng.</small>
                </> : <p>Đăng nhập để dùng thông tin nhận hàng đã lưu.</p>}
              </dd>
            </div>
            <div className="cart-grand-total"><dt>Tổng cộng</dt><dd aria-live="polite">{money(totalAmount)}</dd></div>
          </dl>
        </aside>
        </div>
      </div>
      <div className="cart-bottom-actions">
        <Link href="/menu" className="cart-continue"><ArrowLeftOutlined/> Tiếp tục mua sắm</Link>
        <Button type="primary" size="large" className="cart-checkout" disabled={!selectedItems.length} onClick={startCheckout} icon={<ArrowRightOutlined/>} iconPlacement="end">Tiến hành đặt hàng</Button>
      </div>
    </>}
    <CheckoutModal open={checkoutOpen} onClose={() => setCheckoutOpen(false)} items={selectedItems} onOrderSuccess={orderSuccess}/>
    {createdOrder && <VietQRModal open onClose={() => { setCreatedOrder(null); navigate('/account/orders') }} paymentInfo={createdOrder.paymentInfo || null} orderCode={createdOrder.orderCode} amount={createdOrder.totalAmount} onPaymentSuccess={() => {}}/>}
  </main>
}
