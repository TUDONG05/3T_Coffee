import test from 'node:test'
import assert from 'node:assert/strict'
import { buildChatHistory, createChatConversation } from '../src/services/chatConversation.ts'

const reply = answer => ({ answer, sources: [], products: [], warnings: [] })
const deferred = () => { let resolve; const promise = new Promise(done => { resolve = done }); return { promise, resolve } }

test('history keeps recent complete pairs within message and total-character limits', () => {
  const messages = Array.from({ length: 20 }, (_, index) => ({ id: index, role: index % 2 ? 'assistant' : 'user', content: 'x'.repeat(1800) }))
  messages.push({ id: 20, role: 'user', content: 'unfinished' })
  const history = buildChatHistory(messages)
  assert.equal(history.length % 2, 0)
  assert.ok(history.length <= 12)
  assert.ok(history.reduce((sum, turn) => sum + turn.content.length, 0) <= 12000)
  assert.equal(history.at(-1).role, 'assistant')
  assert.ok(!history.some(turn => turn.content === 'unfinished'))
  const reserved = buildChatHistory(messages, 'q'.repeat(2000))
  assert.ok(reserved.reduce((sum, turn) => sum + turn.content.length, 2000) <= 12000)
})

test('canonical product cards remain available for follow-up references', () => {
  const history = buildChatHistory([
    { id: 1, role: 'user', content: 'Gợi ý món' },
    { id: 2, role: 'assistant', content: 'Bạn xem hai món này nhé.', reply: { products: [{ id: 1, name: 'Cà phê sữa', price: 35000 }, { id: 2, name: 'Trà đào', price: 40000 }] } },
  ])
  assert.match(history[1].content, /Món 2: Trà đào \(40000 VND\)/)
})

test('failed turn retries the same user message and excludes it from prior history', async () => {
  const requests = []
  let fail = true
  const chat = createChatConversation(async body => {
    requests.push(body)
    if (fail) { fail = false; throw new Error('Temporary outage') }
    return reply('A useful answer')
  }, () => {})
  await chat.submit(' Coffee? ')
  assert.equal(chat.getState().messages.length, 1)
  assert.equal(chat.getState().error, 'Temporary outage')
  await chat.retry()
  assert.deepEqual(requests.map(request => request.history), [[], []])
  assert.equal(chat.getState().messages.length, 2)
  assert.equal(chat.getState().messages[0].content, 'Coffee?')
  assert.equal(chat.getState().error, '')
})

test('new conversation and disposal ignore late replies and stop duplicate sends', async () => {
  const wait = deferred()
  let calls = 0
  const chat = createChatConversation(async () => { calls++; return wait.promise }, () => {})
  const first = chat.submit('One')
  await chat.submit('Two')
  assert.equal(calls, 1)
  chat.reset()
  wait.resolve(reply('Old private response'))
  await first
  assert.deepEqual(chat.getState().messages, [])
  const pending = deferred()
  let updates = 0
  const disposed = createChatConversation(() => pending.promise, () => { updates++ })
  const request = disposed.submit('Question')
  disposed.dispose()
  const before = updates
  pending.resolve(reply('Late'))
  await request
  assert.equal(updates, before)
})

test('new question replaces a failed turn and retains successful conversation pairs', async () => {
  let calls = 0
  const chat = createChatConversation(async () => { if (++calls === 2) throw new Error('Offline'); return reply('Answer') }, () => {})
  await chat.submit('First')
  await chat.submit('Failed question')
  await chat.submit('Different question')
  assert.deepEqual(chat.getState().messages.map(message => message.content), ['First','Answer','Different question','Answer'])
})

test('a late reply from the previous conversation cannot release the current busy state', async () => {
  const first = deferred()
  const second = deferred()
  let calls = 0
  const chat = createChatConversation(() => ++calls === 1 ? first.promise : second.promise, () => {})
  const old = chat.submit('Old question')
  chat.reset()
  const current = chat.submit('Current question')
  first.resolve(reply('Stale answer'))
  await old
  assert.equal(chat.getState().pending, true)
  assert.equal(chat.getState().messages[0].content, 'Current question')
  second.resolve(reply('Current answer'))
  await current
  assert.equal(chat.getState().pending, false)
  assert.equal(chat.getState().messages.at(-1).content, 'Current answer')
})
