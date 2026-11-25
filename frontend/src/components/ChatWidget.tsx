import { useEffect, useRef, useState } from 'react'
import { CloseOutlined, CommentOutlined, PlusOutlined, SendOutlined } from '@ant-design/icons'
import { useAuth } from '../context/AuthContext'
import { Link } from './navigation'
import { createChatConversation } from '../services/chatConversation'
import { formatChatAnswer } from '../services/chatFormatting'
import type { ChatReply, ChatState } from '../services/chatConversation'
import './chat-widget.css'

const suggestions = ['Gợi ý một món dễ uống', 'Quán có những loại cà phê nào?', 'Chính sách đổi trả của quán']
const money = (value: number) => new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND', maximumFractionDigits: 0 }).format(value)
const safeImage = (value: string | null) => value && (/^https?:\/\//i.test(value) || /^\/(?!\/)/.test(value)) ? value : null

export default function ChatWidget() {
  const { api, getGeneration } = useAuth()
  const [open, setOpen] = useState(false)
  const [draft, setDraft] = useState('')
  const [state, setState] = useState<ChatState>({ messages: [], pending: false, error: '', failedId: null })
  const conversation = useRef<ReturnType<typeof createChatConversation> | null>(null)
  const input = useRef<HTMLTextAreaElement>(null)
  const launcher = useRef<HTMLButtonElement>(null)
  const transcript = useRef<HTMLDivElement>(null)
  const composing = useRef(false)

  useEffect(() => {
    const ownerGeneration = getGeneration()
    const current = createChatConversation(async body => {
      const response = await api.request<ChatReply>('/chat/messages', { method: 'POST', auth: false, body })
      if (getGeneration() !== ownerGeneration) throw new Error('Phiên đăng nhập đã thay đổi. Hãy bắt đầu hội thoại mới.')
      return response
    }, setState)
    conversation.current = current
    return () => { current.dispose(); if (conversation.current === current) conversation.current = null }
  }, [api, getGeneration])
  useEffect(() => { if (open) input.current?.focus() }, [open])
  useEffect(() => {
    if (open && transcript.current) transcript.current.scrollTop = transcript.current.scrollHeight
  }, [open, state.messages, state.pending, state.error])

  function close() { setOpen(false); launcher.current?.focus() }
  function send(value = draft) {
    if (!value.trim() || state.pending) return
    setDraft(''); void conversation.current?.submit(value)
  }
  function newConversation() {
    conversation.current?.reset(); setDraft(''); input.current?.focus()
  }

  return <div className="coffee-chat">
    {open && <section id="coffee-chat-panel" className="coffee-chat-panel" role="dialog" aria-labelledby="coffee-chat-title" onKeyDown={event => {
      if (event.key === 'Escape') { event.stopPropagation(); close() }
    }}>
      <header className="coffee-chat-header">
        <span className="coffee-chat-brand" aria-hidden="true"><CommentOutlined/></span>
        <div><h2 id="coffee-chat-title">3T Coffee</h2><p>Tư vấn món & giải đáp cùng AI</p></div>
        <button type="button" className="coffee-chat-icon-button" onClick={newConversation} title="Hội thoại mới" aria-label="Bắt đầu hội thoại mới"><PlusOutlined/></button>
        <button type="button" className="coffee-chat-icon-button" onClick={close} title="Đóng hội thoại" aria-label="Đóng hội thoại"><CloseOutlined/></button>
      </header>
      <div ref={transcript} className="coffee-chat-transcript" role="log" aria-label="Nội dung hội thoại" aria-live="polite" aria-relevant="additions text" aria-busy={state.pending} tabIndex={0}>
        {!state.messages.length && <div className="coffee-chat-welcome">
          <div className="coffee-chat-welcome-mark" aria-hidden="true">3T</div>
          <h3>Một món ngon cho hôm nay?</h3>
          <p>Chào bạn! Mình có thể gợi ý đồ uống và giải đáp thông tin từ tài liệu của quán.</p>
          <div className="coffee-chat-suggestions">{suggestions.map(suggestion => <button key={suggestion} type="button" onClick={() => send(suggestion)}>{suggestion}<span aria-hidden="true">↗</span></button>)}</div>
        </div>}
        {state.messages.map(message => <article key={message.id} className={`coffee-chat-message coffee-chat-message-${message.role}`} aria-label={message.role === 'user' ? 'Bạn' : 'Trợ lý 3T Coffee'}>
          <span className="coffee-chat-message-label">{message.role === 'user' ? 'Bạn' : '3T Coffee'}</span>
          <div className="coffee-chat-message-text">{message.role === 'assistant' ? formatChatAnswer(message.content) : message.content}</div>
          {message.reply?.products?.filter(product => Number.isSafeInteger(product.id) && product.id > 0 && Number.isFinite(product.price) && product.price >= 0).slice(0, 3).map(product => <Link className="coffee-chat-product" key={product.id} href={`/products/${product.id}`}>
            {safeImage(product.imageUrl) ? <img src={safeImage(product.imageUrl)!} alt="" width={46} height={46} loading="lazy" onError={event => { event.currentTarget.style.display = 'none' }}/>
              : <span className="coffee-chat-product-placeholder" aria-hidden="true">3T</span>}
            <span><strong>{product.name}</strong><small>{money(product.price)}</small></span>
          </Link>)}
          {message.reply?.warnings?.map((warning, index) => <p key={index} className="coffee-chat-warning">{warning}</p>)}
        </article>)}
        {state.pending && <div className="coffee-chat-thinking" role="status"><span aria-hidden="true"><i/><i/><i/></span>Đang tìm câu trả lời…</div>}
        {state.error && <div className="coffee-chat-error" role="alert"><p>{state.error}</p><button type="button" onClick={() => void conversation.current?.retry()}>Thử gửi lại</button></div>}
      </div>
      <form className="coffee-chat-composer" onSubmit={event => { event.preventDefault(); send() }}>
        <label className="sr-only" htmlFor="coffee-chat-input">Nhập câu hỏi cho trợ lý 3T Coffee</label>
        <div className="coffee-chat-input-row">
          <textarea ref={input} id="coffee-chat-input" name="chat-message" autoComplete="off" rows={2} maxLength={2000} value={draft} onChange={event => setDraft(event.target.value)} placeholder="Bạn muốn tìm món gì…" disabled={state.pending}
            onCompositionStart={() => { composing.current = true }} onCompositionEnd={() => { composing.current = false }}
            onKeyDown={event => { if (event.key === 'Enter' && !event.shiftKey && !composing.current && !event.nativeEvent.isComposing) { event.preventDefault(); send() } }}/>
          <button type="submit" className="coffee-chat-send" aria-label="Gửi tin nhắn" disabled={state.pending || !draft.trim()}><SendOutlined/></button>
        </div>
        <div className="coffee-chat-composer-help"><span>Enter để gửi · Shift+Enter xuống dòng</span><span>{draft.length}/2000</span></div>
      </form>
    </section>}
    <button ref={launcher} className={`coffee-chat-launcher${open ? ' is-open' : ''}`} type="button" onClick={() => open ? close() : setOpen(true)} aria-label={open ? 'Thu gọn trợ lý 3T Coffee' : 'Mở trò chuyện với trợ lý 3T Coffee'} aria-expanded={open} aria-controls="coffee-chat-panel">
      {open ? <CloseOutlined/> : <CommentOutlined/>}<span className="coffee-chat-launcher-label">Hỏi 3T Coffee</span>
    </button>
  </div>
}
