import test from 'node:test'
import assert from 'node:assert/strict'
import { createApiClient, ApiError } from '../src/services/api.ts'

const user = { id: 1, email: 'test@example.com', fullName: 'Khách hàng', phone: '', roles: ['CUSTOMER'] }
const initial = { accessToken: 'old-access', refreshToken: 'old-refresh', expiresIn: 900, user }
const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })

function setup(transport, value = initial) {
  let session = value
  const client = createApiClient({ getSession: () => session, saveSession: (next) => { session = next }, transport })
  return { client, session: () => session, clear: () => { session = null } }
}

test('profile validation failures explain the field and keep the current session', async () => {
  for (const [detail, expected] of [
    ['Full name must not be blank', /họ và tên/],
    ['Full name must not exceed 150 characters', /150/],
    ['Phone must not exceed 30 characters', /30/],
    ['Phone must contain 9-15 digits and valid formatting', /9–15/],
  ]) {
    const { client, session } = setup(async () => json({ detail }, 400))
    await assert.rejects(client.request('/users/me', { method: 'PUT', body: {} }), expected)
    assert.equal(session(), initial)
  }
})

test('gửi bearer token và đọc response 204 khi cập nhật mật khẩu', async () => {
  const { client } = setup(async (url, options) => {
    assert.equal(url, '/api/users/me/password')
    assert.equal(options.headers.Authorization, 'Bearer old-access')
    assert.deepEqual(JSON.parse(options.body), { currentPassword: 'Old12345', newPassword: 'New12345' })
    return new Response(null, { status: 204 })
  })
  assert.equal(await client.request('/users/me/password', { method: 'PUT', body: { currentPassword: 'Old12345', newPassword: 'New12345' } }), undefined)
})

test('hai request hết hạn dùng chung một lần refresh và thử lại bằng token mới', async () => {
  let refreshCount = 0
  const next = { ...initial, accessToken: 'new-access', refreshToken: 'new-refresh' }
  const { client, session } = setup(async (url, options) => {
    if (url === '/api/auth/refresh') {
      refreshCount++
      await new Promise((resolve) => setTimeout(resolve, 10))
      return json(next)
    }
    return options.headers.Authorization === 'Bearer new-access' ? json(user) : json({}, 401)
  })
  assert.deepEqual(await Promise.all([client.request('/users/me'), client.request('/users/me')]), [user, user])
  assert.equal(refreshCount, 1)
  assert.equal(session().refreshToken, 'new-refresh')
})

test('refresh không hợp lệ xóa phiên và trả thông báo tiếng Việt', async () => {
  const { client, session } = setup(async () => json({}, 401))
  await assert.rejects(client.request('/users/me'), (error) => error instanceof ApiError && error.status === 401 && /đăng nhập/.test(error.message))
  assert.equal(session(), null)
})

test('đăng nhập sai không tự refresh phiên cũ', async () => {
  const urls = []
  const { client } = setup(async (url) => { urls.push(url); return json({ detail: 'Invalid email or password' }, 401) })
  await assert.rejects(client.request('/auth/login', { method: 'POST', auth: false, body: {} }), /Email hoặc mật khẩu/)
  assert.deepEqual(urls, ['/api/auth/login'])
})

test('refresh đang chạy không khôi phục phiên sau khi người dùng đăng xuất', async () => {
  let release
  let started
  const ready = new Promise((resolve) => { started = resolve })
  const { client, session, clear } = setup(async (url) => {
    if (url === '/api/auth/refresh') {
      started()
      await new Promise((resolve) => { release = resolve })
      return json({ ...initial, accessToken: 'new' })
    }
    return json({}, 401)
  })
  const request = client.request('/users/me')
  await ready
  clear()
  release()
  await assert.rejects(request, ApiError)
  assert.equal(session(), null)
})

test('lỗi kết nối được diễn đạt rõ và giữ phiên để thử lại', async () => {
  const { client, session } = setup(async () => { throw new TypeError('Failed to fetch') })
  await assert.rejects(client.request('/users/me'), /kết nối/)
  assert.equal(session().accessToken, 'old-access')
})

test('đặt lại mật khẩu báo link hết hạn, không báo lỗi đăng nhập', async () => {
  const { client } = setup(async () => json({ detail: 'Invalid or expired reset token' }, 401), null)
  await assert.rejects(client.request('/auth/reset-password', { method: 'POST', auth: false, body: {} }), /hết hạn/)
})

test('nhập sai mật khẩu hiện tại không refresh hoặc xóa phiên', async () => {
  const urls = []
  const { client, session } = setup(async (url) => {
    urls.push(url)
    return json({ detail: 'Current password is incorrect' }, 401)
  })
  await assert.rejects(client.request('/users/me/password', { method: 'PUT', body: {} }), /Mật khẩu hiện tại/)
  assert.deepEqual(urls, ['/api/users/me/password'])
  assert.equal(session().accessToken, 'old-access')
})

test('không gửi lại thay đổi của tài khoản A bằng token của tài khoản B', async () => {
  let release
  let started
  let session = initial
  const ready = new Promise((resolve) => { started = resolve })
  let calls = 0
  const client = createApiClient({
    getSession: () => session,
    saveSession: (next) => { session = next },
    transport: async () => {
      calls++
      if (calls === 1) { started(); await new Promise((resolve) => { release = resolve }) }
      return calls === 1 ? json({}, 401) : json(user)
    },
  })
  const request = client.request('/users/me', { method: 'PUT', body: { fullName: 'Thông tin A' } })
  await ready
  session = { ...initial, accessToken: 'B-access', refreshToken: 'B-refresh', user: { ...user, id: 2 } }
  release()
  await assert.rejects(request, /Phiên đăng nhập/)
  assert.equal(calls, 1)
  assert.equal(session.user.id, 2)
})

test('bỏ response thành công nếu phiên đã được thay thế, kể cả cùng người dùng', async () => {
  let release
  let started
  let generation = 1
  const ready = new Promise((resolve) => { started = resolve })
  const client = createApiClient({ getSession: () => initial, getGeneration: () => generation, saveSession: () => {}, transport: async () => {
    started()
    await new Promise((resolve) => { release = resolve })
    return json(user)
  } })
  const request = client.request('/users/me', { method: 'PUT', body: { fullName: 'Old value' } })
  await ready
  generation++
  release()
  await assert.rejects(request, /Phiên đăng nhập đã thay đổi/)
})

test('mật khẩu hiện tại sai sau refresh vẫn giữ phiên mới', async () => {
  const next = { ...initial, accessToken: 'new-access', refreshToken: 'new-refresh' }
  const { client, session } = setup(async (url, options) => {
    if (url === '/api/auth/refresh') return json(next)
    return options.headers.Authorization === 'Bearer new-access'
      ? json({ detail: 'Current password is incorrect' }, 401) : json({}, 401)
  })
  await assert.rejects(client.request('/users/me/password', { method: 'PUT', body: {} }), /Mật khẩu hiện tại/)
  assert.equal(session().refreshToken, 'new-refresh')
})

test('đổi mật khẩu với access token hết hạn vẫn refresh và hoàn tất', async () => {
  const { client } = setup(async (url, options) => {
    if (url === '/api/auth/refresh') return json({ ...initial, accessToken: 'new-access' })
    return options.headers.Authorization === 'Bearer new-access' ? new Response(null, { status: 204 }) : json({}, 401)
  })
  assert.equal(await client.request('/users/me/password', { method: 'PUT', body: {} }), undefined)
})

test('refresh không ghi đè hồ sơ vừa được cập nhật trong lúc chờ', async () => {
  let session = initial
  let release
  let started
  const ready = new Promise((resolve) => { started = resolve })
  const client = createApiClient({ getSession: () => session, saveSession: (next) => { session = next }, transport: async (url, options) => {
    if (url === '/api/auth/refresh') {
      started()
      await new Promise((resolve) => { release = resolve })
      return json({ ...initial, accessToken: 'new-access', refreshToken: 'new-refresh' })
    }
    return options.headers.Authorization === 'Bearer new-access' ? json({ ok: true }) : json({}, 401)
  } })
  const request = client.request('/users/me')
  await ready
  session = { ...session, user: { ...user, fullName: 'Tên mới', phone: '0987654321', deliveryAddress: '12 Nguyễn Trãi, TP.HCM' } }
  release()
  await request
  assert.equal(session.user.fullName, 'Tên mới')
  assert.equal(session.user.phone, '0987654321')
  assert.equal(session.user.deliveryAddress, '12 Nguyễn Trãi, TP.HCM')
  assert.equal(session.accessToken, 'new-access')
})

test('review errors keep the server explanation instead of a generic permission message', async () => {
  const client = createApiClient({
    getSession: () => ({ accessToken: 'a', refreshToken: 'r', expiresIn: 1, user: { id: 1, email: 'a@b.c', fullName: 'A', phone: null, deliveryAddress: null, roles: ['CUSTOMER'], passwordLoginEnabled: true } }),
    saveSession: () => {},
    transport: async () => new Response(JSON.stringify({ detail: 'Bạn chỉ có thể đánh giá món đã mua và nhận hàng.' }), { status: 403, headers: { 'Content-Type': 'application/json' } }),
  })
  await assert.rejects(() => client.request('/reviews', { method: 'POST', body: { productId: 1, rating: 5, comment: '' } }), (error) => {
    assert.equal(error.status, 403)
    assert.match(error.message, /đã mua/)
    return true
  })
})
