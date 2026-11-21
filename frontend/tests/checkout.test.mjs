import test from 'node:test'
import assert from 'node:assert/strict'
import { prepareCheckoutSubmission } from '../src/services/checkout.ts'
import { createApiClient } from '../src/services/api.ts'

function storage() {
  const values = new Map()
  return { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value), removeItem: key => values.delete(key), values }
}
const payload = { customerName: 'Buyer', customerPhone: '0348901578', items: [{ productId: 1, quantity: 2, unitPrice: 35000 }] }

test('retry keys survive repeated checkout attempts and are isolated by account and payload', async () => {
  const store = storage()
  const first = await prepareCheckoutSubmission(1, payload, store)
  const retry = await prepareCheckoutSubmission(1, { ...payload }, store)
  assert.equal(retry.key, first.key)
  assert.notEqual((await prepareCheckoutSubmission(2, payload, store)).key, first.key)
  assert.notEqual((await prepareCheckoutSubmission(1, { ...payload, customerName: 'Other' }, store)).key, first.key)
  assert.ok([...store.values.values()].every(value => /^[0-9a-f-]{36}$/.test(value)))
  assert.ok([...store.values.keys()].every(value => !value.includes('Buyer') && !value.includes('0348901578')))
})

test('a known successful checkout allows a later intentional order with the same products', async () => {
  const store = storage()
  const first = await prepareCheckoutSubmission(3, payload, store)
  first.complete()
  assert.notEqual((await prepareCheckoutSubmission(3, payload, store)).key, first.key)
})

test('retry protection still works in memory when browser storage is disabled', async () => {
  const blocked = { getItem() { throw new Error('Blocked') }, setItem() { throw new Error('Blocked') }, removeItem() { throw new Error('Blocked') } }
  const first = await prepareCheckoutSubmission(4, payload, blocked)
  assert.equal((await prepareCheckoutSubmission(4, payload, blocked)).key, first.key)
  first.complete()
})

test('access token refresh retries order creation with the same idempotency key', async () => {
  let session = { accessToken: 'old', refreshToken: 'refresh', user: { id: 5, email: 'user@local', fullName: 'Buyer', roles: ['CUSTOMER'] } }
  const key = crypto.randomUUID()
  const orderKeys = []
  const api = createApiClient({ getSession: () => session, saveSession: value => { session = value }, transport: async (url, init) => {
    if (url === '/api/auth/refresh') return Response.json({ ...session, accessToken: 'new' })
    orderKeys.push(init.headers['Idempotency-Key'])
    return init.headers.Authorization === 'Bearer old' ? Response.json({}, { status: 401 }) : Response.json({ id: 99 })
  } })
  assert.equal((await api.request('/orders', { method: 'POST', body: payload, idempotencyKey: key })).id, 99)
  assert.deepEqual(orderKeys, [key, key])
})

test('changed catalog price produces an order message rather than an email conflict', async () => {
  const message = 'Giá món đã thay đổi. Vui lòng tải lại giỏ hàng và xác nhận giá mới.'
  const api = createApiClient({ getSession: () => null, saveSession() {}, transport: async () => Response.json({ detail: message }, { status: 409 }) })
  await assert.rejects(api.request('/orders', { method: 'POST', auth: false }), error => error.status === 409 && error.message === message)
})
