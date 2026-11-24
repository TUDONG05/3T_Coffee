import test from 'node:test'
import assert from 'node:assert/strict'
import { createApiClient, ApiError } from '../src/services/api.ts'

const session = { accessToken: 'token', refreshToken: 'refresh', user: { id: 1, fullName: 'Test', email: 'test@example.com', roles: ['CUSTOMER'] } }

test('cart dependency outage keeps the signed-in session and does not refresh it', async () => {
  let saved = false
  let calls = 0
  const api = createApiClient({ getSession: () => session, saveSession() { saved = true }, transport: async () => {
    calls++
    return new Response(null, { status: 503 })
  } })
  await assert.rejects(api.request('/cart'), error => error instanceof ApiError && error.status === 503)
  assert.equal(calls, 1)
  assert.equal(saved, false)
})

test('cart mutations send bearer authentication and accept an empty 204 response', async () => {
  let captured
  const api = createApiClient({ getSession: () => session, saveSession() {}, transport: async (url, init) => {
    captured = { url, init }
    return new Response(null, { status: 204 })
  } })
  await api.request('/cart/items', { method: 'POST', body: { productId: 12, quantity: 2, options: 'less ice' } })
  assert.equal(captured.url, '/api/cart/items')
  assert.equal(captured.init.headers.Authorization, 'Bearer token')
  assert.deepEqual(JSON.parse(captured.init.body), { productId: 12, quantity: 2, options: 'less ice' })
})

test('cart limit conflicts preserve the backend explanation rather than an email error', async () => {
  const api = createApiClient({ getSession: () => session, saveSession() {}, transport: async () => Response.json({ detail: 'Maximum quantity is 99.' }, { status: 409 }) })
  await assert.rejects(api.request('/cart/items', { method: 'POST', body: { productId: 1, quantity: 99 } }), error => error instanceof ApiError && error.status === 409 && error.message === 'Maximum quantity is 99.')
})
