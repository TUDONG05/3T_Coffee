import test from 'node:test'
import assert from 'node:assert/strict'
import { createApiClient, ApiError } from '../src/services/api.ts'

test('public chat does not send a stored account token or refresh private authentication', async () => {
  const session = { accessToken: 'private', refreshToken: 'private-refresh', user: { id: 1 } }
  let called = 0
  const api = createApiClient({ getSession: () => session, saveSession: () => assert.fail('must not change account'), transport: async (url, options) => {
    called++
    assert.equal(url, '/api/chat/messages')
    assert.equal(options.headers.Authorization, undefined)
    assert.deepEqual(JSON.parse(options.body), { message: 'Tư vấn cà phê', history: [] })
    return new Response(JSON.stringify({ answer: 'Xin chào', products: [], sources: [], warnings: [] }), { status: 200 })
  } })
  assert.equal((await api.request('/chat/messages', { method: 'POST', auth: false, body: { message: 'Tư vấn cà phê', history: [] } })).answer, 'Xin chào')
  assert.equal(called, 1)
})

test('chat rate limit preserves the safe backend message and retry delay', async () => {
  const api = createApiClient({ getSession: () => null, saveSession: () => {}, transport: async () => new Response(JSON.stringify({ detail: 'Bạn gửi hơi nhanh. Vui lòng thử lại sau.' }), { status: 429, headers: { 'Retry-After': '20' } }) })
  await assert.rejects(api.request('/chat/messages', { method: 'POST', auth: false, body: { message: 'Xin chào', history: [] } }), error => {
    assert.ok(error instanceof ApiError)
    assert.equal(error.status, 429)
    assert.equal(error.retryAfterSeconds, 20)
    assert.match(error.message, /Bạn gửi hơi nhanh/)
    return true
  })
})
