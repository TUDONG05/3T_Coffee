import { useEffect, useRef, useState } from 'react'
import { CloseOutlined, CommentOutlined, PlusOutlined, SendOutlined, ShoppingCartOutlined } from '@ant-design/icons'
import { useAuth } from '../context/AuthContext'
import { useCart } from '../context/CartContext'
import { Link } from './navigation'
import CheckoutModal from './CheckoutModal'
import VietQRModal from './VietQRModal'
import { createChatConversation } from '../services/chatConversation'
import { formatChatAnswer } from '../services/chatFormatting'
import { orderDetailPath } from '../services/orderNavigation'
import type { ChatProduct, ChatReply, ChatState } from '../services/chatConversation'
import type { CartItem, Order } from '../types'
import './chat-widget.css'

const suggestions = ['Gợi ý một món dễ uống', 'Quán có những loại cà phê nào?', 'Chính sách đổi trả của quán']
const adminSuggestions = ['Đơn nào đang chờ thanh toán?', 'Những món nào đang hết hàng?', 'Liệt kê 5 đơn mới nhất']
const money = (value: number) => new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND', maximumFractionDigits: 0 }).format(value)
const safeImage = (value: string | null) => value && (/^https?:\/\//i.test(value) || /^\/(?!\/)/.test(value)) ? value : null

function ChatAvatar() {
  return <img className="coffee-chat-avatar" src="/images/logo.png" alt="" width={24} height={24}/>
}

/** `admin` starts the widget as the admin assistant; `switchable` lets an administrator flip to the customer assistant and back. */
export default function ChatWidget({ admin = false, switchable = false }: { admin?: boolean; switchable?: boolean }) {
  const { api, getGeneration, session } = useAuth()
  const { items, addToCart, loading: cartLoading, pending: cartPending, error: cartError } = useCart()
  const [asAdmin, setAsAdmin] = useState(admin)
  const [open, setOpen] = useState(false)
  const [draft, setDraft] = useState('')
  const [state, setState] = useState<ChatState>({ messages: [], pending: false, error: '', failedId: null })
  const [addingId, setAddingId] = useState<number | null>(null)
  const [cartNotice, setCartNotice] = useState('')
  const [checkoutItems, setCheckoutItems] = useState<CartItem[] | null>(null)
  const [createdOrder, setCreatedOrder] = useState<Order | null>(null)
  const [paymentOpen, setPaymentOpen] = useState(false)
  const conversation = useRef<ReturnType<typeof createChatConversation> | null>(null)
  const input = useRef<HTMLTextAreaElement>(null)
  const launcher = useRef<HTMLButtonElement>(null)
  const transcript = useRef<HTMLDivElement>(null)
  const checkoutHeading = useRef<HTMLHeadingElement>(null)
  const composing = useRef(false)
  const availableItems = items.filter(item => item.available !== false)
  const cartQuantity = availableItems.reduce((total, item) => total + item.quantity, 0)
  const cartBusy = cartLoading || cartPending || addingId !== null
  const paymentInfo = createdOrder?.paymentMethod === 'VIETQR' ? createdOrder.paymentInfo : null

  useEffect(() => {
    const ownerGeneration = getGeneration()
    const current = createChatConversation(async body => {
      const response = await api.request<ChatReply>(asAdmin ? '/admin/chat/messages' : '/chat/messages', { method: 'POST', auth: asAdmin, body })
      if (getGeneration() !== ownerGeneration) throw new Error('Phiên đăng nhập đã thay đổi. Hãy bắt đầu hội thoại mới.')
      return response
    }, setState)
    conversation.current = current
    return () => { current.dispose(); if (conversation.current === current) conversation.current = null }
  }, [api, getGeneration, asAdmin])
  useEffect(() => {
    if (!open) return
    if (checkoutItems) checkoutHeading.current?.focus()
    else if (!paymentOpen) input.current?.focus()
  }, [open, checkoutItems, paymentOpen])
  useEffect(() => {
    if (open && transcript.current) transcript.current.scrollTop = transcript.current.scrollHeight
  }, [open, checkoutItems, state.messages, state.pending, state.error])

  function close() { setOpen(false); launcher.current?.focus() }
  function send(value = draft) {
    if (!value.trim() || state.pending) return
    setDraft(''); void conversation.current?.submit(value)
  }
  function switchMode(next: boolean) {
    if (next === asAdmin) return
    setAsAdmin(next); setDraft(''); setCartNotice('')
    setState({ messages: [], pending: false, error: '', failedId: null })
  }
  function newConversation() {
    conversation.current?.reset(); setDraft(''); setCartNotice(''); input.current?.focus()
  }

  async function addProduct(product: ChatProduct) {
    if (cartBusy) return
    if (!session) {
      close()
      await addToCart(product)
      return
    }
    setAddingId(product.id)
    setCartNotice('')
    try {
      if (await addToCart(product)) setCartNotice(`Đã thêm ${product.name} vào giỏ hàng.`)
    } finally {
      setAddingId(null)
    }
  }

  function orderSuccess(order: Order) {
    setCreatedOrder(order)
    setCartNotice('')
    setPaymentOpen(order.paymentMethod === 'VIETQR' && !!order.paymentInfo)
  }

  return <div className="coffee-chat">
    {open && <section id="coffee-chat-panel" className="coffee-chat-panel" role="dialog" aria-labelledby="coffee-chat-title" onKeyDown={event => {
      if (event.key === 'Escape' && !checkoutItems && !paymentOpen) { event.stopPropagation(); close() }
    }}>
      <header className="coffee-chat-header">
        <span className="coffee-chat-brand" aria-hidden="true"><CommentOutlined/></span>
        <div><h2 id="coffee-chat-title">{asAdmin ? 'Trợ lý quản trị' : '3T Coffee'}</h2><p>{checkoutItems ? 'Đặt hàng' : asAdmin ? 'Tra cứu đơn hàng, món, người dùng' : 'Tư vấn món & giải đáp cùng AI'}</p></div>
        {!checkoutItems && <>
          <button type="button" className="coffee-chat-icon-button" onClick={newConversation} title="Hội thoại mới" aria-label="Bắt đầu hội thoại mới"><PlusOutlined/></button>
          <button type="button" className="coffee-chat-icon-button" onClick={close} title="Đóng hội thoại" aria-label="Đóng hội thoại"><CloseOutlined/></button>
        </>}
      </header>
      {switchable && !checkoutItems && <div className="coffee-chat-modes" role="group" aria-label="Chọn trợ lý">
        <button type="button" aria-pressed={asAdmin} onClick={() => switchMode(true)}>Quản trị</button>
        <button type="button" aria-pressed={!asAdmin} onClick={() => switchMode(false)}>Khách hàng</button>
      </div>}
      {checkoutItems ? <section className="coffee-chat-checkout" aria-labelledby="coffee-chat-checkout-title">
        <h3 id="coffee-chat-checkout-title" ref={checkoutHeading} tabIndex={-1}>Xác nhận thông tin đặt hàng</h3>
        <CheckoutModal inline open items={checkoutItems} onClose={() => setCheckoutItems(null)} onOrderSuccess={orderSuccess}/>
      </section> : <>
      <div ref={transcript} className="coffee-chat-transcript" role="log" aria-label="Nội dung hội thoại" aria-live="polite" aria-relevant="additions text" aria-busy={state.pending} tabIndex={0}>
        <article className="coffee-chat-greeting" aria-label="Trợ lý 3T Coffee">
          <ChatAvatar/>
          <p>{asAdmin ? 'Xin chào! Bạn muốn tra cứu gì trong cửa hàng?' : 'Xin chào! 3T Coffee có thể giúp gì cho bạn?'}</p>
        </article>
        {!state.messages.length && <div className="coffee-chat-suggestions">{(asAdmin ? adminSuggestions : suggestions).map(suggestion => <button key={suggestion} type="button" onClick={() => send(suggestion)}>{suggestion}<span aria-hidden="true">↗</span></button>)}</div>}
        {state.messages.map(message => <article key={message.id} className={`coffee-chat-message coffee-chat-message-${message.role}`} aria-label={message.role === 'user' ? 'Bạn' : 'Trợ lý 3T Coffee'}>
          {message.role === 'assistant' ? <ChatAvatar/> : <span className="coffee-chat-message-label">Bạn</span>}
          <div className="coffee-chat-message-text">{message.role === 'assistant' ? formatChatAnswer(message.content) : message.content}</div>
          {message.reply?.products?.filter(product => Number.isSafeInteger(product.id) && product.id > 0 && Number.isFinite(product.price) && product.price >= 0).slice(0, 3).map(product => <div className="coffee-chat-product" key={product.id}>
            <Link className="coffee-chat-product-link" href={`/products/${product.id}`}>
              {safeImage(product.imageUrl) ? <img src={safeImage(product.imageUrl)!} alt="" width={46} height={46} loading="lazy" onError={event => { event.currentTarget.style.display = 'none' }}/>
                : <span className="coffee-chat-product-placeholder" aria-hidden="true">3T</span>}
              <span><strong>{product.name}</strong><small>{money(product.price)}</small></span>
            </Link>
            <button type="button" className="coffee-chat-add" disabled={cartBusy} onClick={() => void addProduct(product)}
              aria-label={`Thêm vào giỏ: ${product.name}`}>
              {addingId === product.id ? 'Đang thêm…' : 'Thêm vào giỏ'}
            </button>
          </div>)}
          {message.reply?.warnings?.map((warning, index) => <p key={index} className="coffee-chat-warning">{warning}</p>)}
        </article>)}
        {state.pending && <div className="coffee-chat-thinking" role="status"><span aria-hidden="true"><i/><i/><i/></span>Đang tìm câu trả lời…</div>}
        {state.error && <div className="coffee-chat-error" role="alert"><p>{state.error}</p><button type="button" onClick={() => void conversation.current?.retry()}>Thử gửi lại</button></div>}
      </div>
      {!asAdmin && session && (cartQuantity > 0 || cartNotice || cartError || createdOrder) && <div className="coffee-chat-cart">
        {cartNotice && <p role="status">{cartNotice}</p>}
        {cartError && <p className="coffee-chat-cart-error" role="alert">{cartError}</p>}
        {createdOrder && <div className="coffee-chat-order">
          <span role="status">Đã tạo đơn <strong>{createdOrder.orderCode}</strong></span>
          <Link href={orderDetailPath(createdOrder.id)} onClick={close}>Xem đơn hàng</Link>
          {paymentInfo && paymentInfo.status !== 'SUCCESS' && <button type="button" onClick={() => setPaymentOpen(true)}>Mở mã VietQR</button>}
        </div>}
        {(cartQuantity > 0 || cartError) && <div className="coffee-chat-cart-actions">
          <Link href="/cart" onClick={close}><ShoppingCartOutlined/> Giỏ hàng ({cartQuantity})</Link>
          {cartQuantity > 0 && <button type="button" disabled={cartBusy || !!cartError} onClick={() => setCheckoutItems(availableItems)}>Đặt hàng</button>}
        </div>}
      </div>}
      <form className="coffee-chat-composer" onSubmit={event => { event.preventDefault(); send() }}>
        <label className="sr-only" htmlFor="coffee-chat-input">Nhập câu hỏi cho trợ lý 3T Coffee</label>
        <div className="coffee-chat-input-row">
          <textarea ref={input} id="coffee-chat-input" name="chat-message" autoComplete="off" rows={2} maxLength={2000} value={draft} onChange={event => setDraft(event.target.value)} placeholder={asAdmin ? 'Hỏi về đơn hàng, món, người dùng…' : 'Bạn muốn tìm món gì…'} disabled={state.pending}
            onCompositionStart={() => { composing.current = true }} onCompositionEnd={() => { composing.current = false }}
            onKeyDown={event => { if (event.key === 'Enter' && !event.shiftKey && !composing.current && !event.nativeEvent.isComposing) { event.preventDefault(); send() } }}/>
          <button type="submit" className="coffee-chat-send" aria-label="Gửi tin nhắn" disabled={state.pending || !draft.trim()}><SendOutlined/></button>
        </div>
        <div className="coffee-chat-composer-help"><span>Enter để gửi · Shift+Enter xuống dòng</span><span>{draft.length}/2000</span></div>
      </form>
      </>}
    </section>}
    {createdOrder && paymentInfo && <VietQRModal key={createdOrder.id} open={paymentOpen} onClose={() => setPaymentOpen(false)}
      paymentInfo={paymentInfo} orderId={createdOrder.id} orderCode={createdOrder.orderCode} amount={createdOrder.totalAmount}
      onOrderUpdated={(updated) => setCreatedOrder(updated)}
      onPaymentSuccess={() => setCreatedOrder(order => order?.paymentInfo ? { ...order, paymentInfo: { ...order.paymentInfo, status: 'SUCCESS' } } : order)}/>}
    <button ref={launcher} className={`coffee-chat-launcher${open ? ' is-open' : ''}`} type="button" disabled={!!checkoutItems} onClick={() => open ? close() : setOpen(true)} aria-label={open ? 'Thu gọn trợ lý 3T Coffee' : 'Mở trò chuyện với trợ lý 3T Coffee'} aria-expanded={open} aria-controls="coffee-chat-panel">
      {open ? <CloseOutlined/> : <CommentOutlined/>}<span className="coffee-chat-launcher-label">Hỏi 3T Coffee</span>
    </button>
  </div>
}
