import test from 'node:test'
import assert from 'node:assert/strict'
import { ApiError } from '../src/services/api.ts'
import { createOrderDetailLoader } from '../src/services/orders.ts'
import { orderDetailId, orderDetailPath } from '../src/services/orderNavigation.ts'

function deferred() {
  let resolve, reject
  const promise = new Promise((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}

test('detail links only accept positive safe integer IDs and reject external login redirects', () => {
  assert.equal(orderDetailId('/account/orders/123'), 123)
  assert.equal(orderDetailPath(123), '/account/orders/123')
  for (const path of ['/account/orders/0', '/account/orders/-1', '/account/orders/1.5', '/account/orders/1e3', '/account/orders/9007199254740992', '/account/orders/1/extra', '//evil.test/account/orders/1', 'https://evil.test/account/orders/1']) {
    assert.equal(orderDetailId(path), null)
  }
  for (const id of [0, -1, 1.5, Infinity]) assert.throws(() => orderDetailPath(id))
})

test('detail reads explicitly avoid the payment service and return the saved order snapshot', async () => {
  let state
  const order = { id: 123, orderCode: 'ORD-SAVED', items: [{ productName: 'Saved Coffee', unitPrice: 35000 }] }
  const loader = createOrderDetailLoader(async path => {
    assert.equal(path, '/orders/123?includePayment=false')
    return order
  }, value => { state = value })
  await loader.load(123)
  assert.equal(state.data, order)
  assert.equal(state.loading, false)
})

test('a slow order response cannot replace a newly selected order', async () => {
  const old = deferred(), recent = deferred()
  let state
  const loader = createOrderDetailLoader(path => path.startsWith('/orders/1?') ? old.promise : recent.promise, value => { state = value })
  const first = loader.load(1)
  const second = loader.load(2)
  recent.resolve({ id: 2 })
  await second
  old.resolve({ id: 1 })
  await first
  assert.equal(state.data.id, 2)
})

test('forbidden and missing orders clear private data and remain distinguishable from retryable outages', async () => {
  for (const status of [403, 404, 503]) {
    let failed = false, state
    const loader = createOrderDetailLoader(async () => {
      if (failed) throw new ApiError('Request failed', status)
      return { id: 1 }
    }, value => { state = value })
    await loader.load(1)
    failed = true
    await loader.load(1)
    assert.equal(state.data, null)
    assert.equal(state.status, status)
    failed = false
    await loader.load(1)
    assert.equal(state.data.id, 1)
  }
})

test('leaving the detail page or changing account cancels pending state writes', async () => {
  const pending = deferred(), states = []
  const loader = createOrderDetailLoader(() => pending.promise, state => states.push(state))
  const work = loader.load(1)
  loader.cancel()
  pending.resolve({ id: 1, userId: 99 })
  await work
  assert.equal(states.length, 1)
  assert.equal(states[0].data, null)
})
