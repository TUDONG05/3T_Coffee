import test from 'node:test'
import assert from 'node:assert/strict'
import { createOrderTracker, orderProgress, ORDER_POLL_INTERVAL } from '../src/services/orderTracking.ts'
import { createOrderDetailLoader } from '../src/services/orders.ts'
import { ApiError } from '../src/services/api.ts'

const snapshot = status => ({ loading: false, data: { id: 1, status }, error: '' })
function clock() {
  let id = 0
  const jobs = new Map()
  return {
    jobs,
    schedule(task, delay) { assert.equal(delay, ORDER_POLL_INTERVAL); jobs.set(++id, task); return id },
    unschedule(id) { jobs.delete(id) },
    async tick() {
      const [id, task] = jobs.entries().next().value
      jobs.delete(id)
      await task()
    },
  }
}

test('progress only reflects backend states, with cancellation distinct from completion', () => {
  const values = ['PENDING', 'CONFIRMED', 'PREPARING', 'SHIPPING', 'COMPLETED']
  values.forEach((value, index) => assert.equal(orderProgress(value).current, index))
  assert.deepEqual(orderProgress('PENDING').stages.map(stage => stage.value), values)
  assert.equal(orderProgress('COMPLETED').terminal, true)
  assert.equal(orderProgress('CANCELLED').cancelled, true)
  assert.equal(orderProgress('CANCELLED').current, -1)
  assert.equal(orderProgress('CANCELLED').terminal, true)
  assert.equal(orderProgress('UNKNOWN').current, -1)
})

test('tracking polls quietly and stops when the backend reports completion or cancellation', async () => {
  for (const terminal of ['COMPLETED', 'CANCELLED']) {
    const timer = clock(), calls = []
    let state = snapshot('PENDING')
    const tracker = createOrderTracker({
      ...timer, getState: () => state, isVisible: () => true,
      load: async background => { calls.push(background); state = snapshot(calls.length === 1 ? 'CONFIRMED' : terminal) },
    })
    await tracker.start()
    assert.deepEqual(calls, [false])
    assert.equal(timer.jobs.size, 1)
    await timer.tick()
    assert.deepEqual(calls, [false, true])
    assert.equal(timer.jobs.size, 0)
    await tracker.visibilityChanged()
    assert.equal(calls.length, 2)
  }
})

test('hidden tabs pause polling and returning to the tab immediately refreshes', async () => {
  const timer = clock()
  let visible = true, calls = 0
  const tracker = createOrderTracker({ ...timer, getState: () => snapshot('SHIPPING'), isVisible: () => visible, load: async () => { calls++ } })
  await tracker.start()
  visible = false
  await tracker.visibilityChanged()
  assert.equal(timer.jobs.size, 0)
  assert.equal(calls, 1)
  visible = true
  await tracker.visibilityChanged()
  assert.equal(calls, 2)
  assert.equal(timer.jobs.size, 1)
  tracker.stop()
  assert.equal(timer.jobs.size, 0)
})

test('slow requests do not overlap even when focus and visibility fire together', async () => {
  const timer = clock()
  let finish, calls = 0
  const pending = new Promise(resolve => { finish = resolve })
  const tracker = createOrderTracker({ ...timer, getState: () => snapshot('PENDING'), isVisible: () => true, load: async () => { calls++; await pending } })
  const first = tracker.start()
  const focus = tracker.visibilityChanged()
  assert.equal(first, focus)
  await Promise.resolve()
  assert.equal(calls, 1)
  tracker.stop()
  finish()
  await first
  assert.equal(timer.jobs.size, 0)
})

test('recoverable outages retry but forbidden or missing orders stop automatic requests', async () => {
  for (const code of [0, 401, 403, 404, 503]) {
    const timer = clock()
    let state = snapshot('PENDING')
    const tracker = createOrderTracker({ ...timer, getState: () => state, isVisible: () => true, load: async () => { state = { ...snapshot('PENDING'), status: code, error: 'Error' } } })
    await tracker.start()
    assert.equal(timer.jobs.size, [401, 403, 404].includes(code) ? 0 : 1)
    tracker.stop()
  }
})

test('background errors retain last data with an error marker, but permission failures clear it', async () => {
  let code = 0, state
  const order = { id: 1, status: 'PREPARING' }
  const loader = createOrderDetailLoader(async () => {
    if (code) throw new ApiError('Unavailable', code)
    return order
  }, value => { state = value })
  await loader.load(1)
  code = 503
  const refresh = loader.load(1, true)
  assert.equal(state.data, order)
  assert.equal(state.loading, false)
  assert.equal(state.refreshing, true)
  await refresh
  assert.equal(state.data, order)
  assert.equal(state.status, 503)
  assert.equal(state.refreshing, false)
  code = 403
  await loader.load(1, true)
  assert.equal(state.data, null)
  assert.equal(state.status, 403)
})
