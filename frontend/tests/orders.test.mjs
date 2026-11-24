import test from 'node:test'
import assert from 'node:assert/strict'
import { canCancelOrder, canPayOrder, createOrderHistoryLoader, notifyOrderCreated, ORDER_CREATED_EVENT, orderHistoryPath, PAYMENT_STATUSES } from '../src/services/orders.ts'

const query = { page: 0, status: '', search: '' }
const page = (code) => ({ content: [{ orderCode: code }], page: 0, size: 10, totalElements: 1, totalPages: 1 })
const deferred = () => { let resolve, reject; const promise = new Promise((yes, no) => { resolve = yes; reject = no }); return { promise, resolve, reject } }

test('creation notifies an already open history to fetch the newly committed order', async () => {
  const target = new EventTarget()
  let state, count = 0, refresh
  const loader = createOrderHistoryLoader(async () => ++count === 1 ? { ...page('OLD'), content: [] } : page('NEW'), value => { state = value })
  await loader.load(query)
  target.addEventListener(ORDER_CREATED_EVENT, event => {
    assert.deepEqual(event.detail, { orderId: 91, userId: 7 })
    refresh = loader.load(query)
  })
  notifyOrderCreated({ id: 91, userId: 7 }, target)
  await refresh
  assert.equal(state.data.content[0].orderCode, 'NEW')
})

test('cancellation is only offered before preparation and payment', () => {
  for (const status of ['PENDING', 'CONFIRMED']) assert.equal(canCancelOrder({ status, paymentStatus: 'UNPAID' }), true)
  for (const status of ['PREPARING', 'SHIPPING', 'COMPLETED', 'CANCELLED']) assert.equal(canCancelOrder({ status, paymentStatus: 'UNPAID' }), false)
  for (const paymentStatus of ['PAID', 'FAILED', 'REFUNDED']) assert.equal(canCancelOrder({ status: 'PENDING', paymentStatus }), false)
})

test('order history encodes literal search/filter values without supplying an owner', () => {
  const url = new URL(orderHistoryPath({ page: 2, status: 'COMPLETED', search: ' ORD_% &  ' }), 'http://local')
  assert.equal(url.searchParams.get('search'), 'ORD_% &')
  assert.equal(url.searchParams.get('page'), '2')
  assert.equal(url.searchParams.get('size'), '10')
  assert.equal(url.searchParams.get('status'), 'COMPLETED')
  assert.equal(url.searchParams.has('userId'), false)
})

test('late success and failure cannot overwrite a more recent history response', async () => {
  for (const failFirst of [false, true]) {
    const old = deferred(), recent = deferred()
    const responses = [old, recent]
    let state
    const loader = createOrderHistoryLoader(() => responses.shift().promise, next => { state = next })
    const first = loader.load(query)
    const second = loader.load({ ...query, status: 'COMPLETED' })
    recent.resolve(page('NEW'))
    await second
    if (failFirst) old.reject(new Error('Old outage'))
    else old.resolve(page('OLD'))
    await first
    assert.equal(state.data.content[0].orderCode, 'NEW')
    assert.equal(state.error, '')
  }
})

test('retrying the same filter clears stale orders and recovers after an outage', async () => {
  let count = 0, state
  const loader = createOrderHistoryLoader(async () => { if (++count === 2) throw new Error('Unavailable'); return page('ORDER') }, next => { state = next })
  await loader.load(query)
  assert.equal(state.data.content.length, 1)
  await loader.load(query)
  assert.equal(state.data, null)
  assert.equal(state.error, 'Unavailable')
  await loader.load(query)
  assert.equal(state.data.content.length, 1)
  assert.equal(state.error, '')
})

test('unmount or account change cancels all pending history state writes', async () => {
  const pending = deferred()
  const states = []
  const loader = createOrderHistoryLoader(() => pending.promise, value => states.push(value))
  const work = loader.load(query)
  loader.cancel()
  pending.resolve(page('PRIVATE'))
  await work
  assert.equal(states.length, 1)
  assert.equal(states[0].data, null)
})

test('only active unpaid VietQR orders expose payment and refunded/failed states remain distinct', () => {
  const order = { paymentMethod: 'VIETQR', paymentStatus: 'UNPAID', status: 'PENDING' }
  assert.equal(canPayOrder(order), true)
  for (const status of ['COMPLETED', 'CANCELLED']) assert.equal(canPayOrder({ ...order, status }), false)
  for (const paymentStatus of ['PAID', 'FAILED', 'REFUNDED']) assert.equal(canPayOrder({ ...order, paymentStatus }), false)
  assert.equal(canPayOrder({ ...order, paymentMethod: 'COD' }), false)
  assert.notEqual(PAYMENT_STATUSES.FAILED.label, PAYMENT_STATUSES.UNPAID.label)
  assert.notEqual(PAYMENT_STATUSES.REFUNDED.label, PAYMENT_STATUSES.UNPAID.label)
})
