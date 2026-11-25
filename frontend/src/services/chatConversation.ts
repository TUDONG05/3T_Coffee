export interface ChatSource {
  documentId: number
  title: string
  filename: string
  chunkIndex: number
  text: string
}

export interface ChatProduct {
  id: number
  name: string
  price: number
  imageUrl: string | null
  description: string | null
}

export interface ChatReply {
  answer: string
  sources: ChatSource[]
  products: ChatProduct[]
  warnings: string[]
}

export interface ChatMessage {
  id: number
  role: 'user' | 'assistant'
  content: string
  reply?: ChatReply
}

export interface ChatTurn { role: 'user' | 'assistant'; content: string }
export interface ChatRequest { message: string; history: ChatTurn[] }
export interface ChatState { messages: ChatMessage[]; pending: boolean; error: string; failedId: number | null }

export function buildChatHistory(messages: ChatMessage[], currentMessage = ''): ChatTurn[] {
  const pairs: ChatTurn[][] = []
  for (let index = 0; index + 1 < messages.length; index += 2) {
    const user = messages[index]
    const assistant = messages[index + 1]
    if (user.role !== 'user' || assistant.role !== 'assistant') continue
    const cards = assistant.reply?.products?.slice(0, 3).map((product, index) => `Món ${index + 1}: ${product.name} (${product.price} VND)`).join('\n')
    const answer = cards ? `${cards}\n${assistant.content}` : assistant.content
    pairs.push([{ role: 'user', content: user.content.slice(0, 2000) }, { role: 'assistant', content: answer.slice(0, 2000) }])
  }
  let chars = 0
  const selected: ChatTurn[][] = []
  for (let index = pairs.length - 1; index >= 0 && selected.length < 6; index--) {
    const pair = pairs[index]
    const size = pair[0].content.length + pair[1].content.length
    if (chars + size + currentMessage.length > 12000) break
    selected.unshift(pair); chars += size
  }
  return selected.flat()
}

/** An in-memory transcript, invalidated on reset or unmount. No browser persistence. */
export function createChatConversation(send: (body: ChatRequest) => Promise<ChatReply>, changed: (state: ChatState) => void) {
  let state: ChatState = { messages: [], pending: false, error: '', failedId: null }
  let version = 0
  let sequence = 0
  let disposed = false
  const publish = (next: ChatState) => { state = next; if (!disposed) changed(state) }

  async function submit(raw: string, retry = false) {
    const message = raw.trim()
    if (disposed || state.pending || !message || message.length > 2000) return
    const current = version
    const previous = state.messages.filter(entry => entry.id !== state.failedId)
    const user: ChatMessage = retry && state.failedId !== null
      ? state.messages.find(entry => entry.id === state.failedId)!
      : { id: ++sequence, role: 'user', content: message }
    const history = buildChatHistory(previous, message)
    publish({ messages: [...previous, user], pending: true, error: '', failedId: null })
    try {
      const reply = await send({ message, history })
      if (disposed || current !== version) return
      publish({ messages: [...previous, user, { id: ++sequence, role: 'assistant', content: reply.answer, reply }], pending: false, error: '', failedId: null })
    } catch (failure) {
      if (disposed || current !== version) return
      publish({ messages: [...previous, user], pending: false, error: failure instanceof Error ? failure.message : 'Chưa gửi được tin nhắn. Bạn thử lại nhé.', failedId: user.id })
    }
  }
  return {
    getState: () => state,
    submit,
    retry: () => {
      const failed = state.messages.find(entry => entry.id === state.failedId)
      return failed ? submit(failed.content, true) : Promise.resolve()
    },
    reset: () => { version++; publish({ messages: [], pending: false, error: '', failedId: null }) },
    dispose: () => { disposed = true; version++ },
  }
}
