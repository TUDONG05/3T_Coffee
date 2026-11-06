import test from 'node:test'
import assert from 'node:assert/strict'
import { createApiClient, ApiError, isSession } from '../src/services/api.ts'

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })

test('bắt đầu đăng ký nhận challenge thay vì phiên đăng nhập', async () => {
  let saved = false
  const client = createApiClient({ getSession: () => null, saveSession: () => { saved = true }, transport: async (url, options) => {
    assert.equal(url, '/api/auth/register')
    assert.equal(options.headers['X-Turnstile-Token'], 'challenge-token')
    assert.equal(options.headers.Authorization, undefined)
    return json({ registrationId: 'pending-id', email: 'test@example.com', expiresIn: 300, retryAfter: 60 }, 202)
  } })
  const pending = await client.request('/auth/register', { method: 'POST', auth: false, turnstileToken: 'challenge-token', body: { email: 'test@example.com', password: 'Example123', fullName: 'Test' } })
  assert.equal(pending.registrationId, 'pending-id')
  assert.equal(isSession(pending), false)
  assert.equal(saved, false)
})

test('OTP giữ số 0 đầu và gửi đúng challenge, không kèm mật khẩu', async () => {
  const client = createApiClient({ getSession: () => null, saveSession: () => {}, transport: async (url, options) => {
    assert.equal(url, '/api/auth/register/verify')
    assert.deepEqual(JSON.parse(options.body), { registrationId: 'pending-id', otp: '012345' })
    assert.equal(options.headers['X-Turnstile-Token'], 'verify-token')
    return json({ accessToken: 'access', refreshToken: 'refresh', user: { id: 1, email: 'test@example.com', fullName: 'Test', roles: ['CUSTOMER'] } }, 201)
  } })
  assert.equal(isSession(await client.request('/auth/register/verify', { method: 'POST', auth: false, turnstileToken: 'verify-token', body: { registrationId: 'pending-id', otp: '012345' } })), true)
})

test('lỗi OTP và thời gian chờ được giữ để giao diện cho thử lại đúng lúc', async () => {
  for (const status of [400, 409, 429, 503]) {
    const client = createApiClient({ getSession: () => null, saveSession: () => {}, transport: async () => json({ title: 'Registration verification failed', detail: 'Vui lòng thử lại sau.', retryAfterSeconds: 42 }, status) })
    await assert.rejects(client.request('/auth/register/resend', { method: 'POST', auth: false, body: { registrationId: 'pending-id' } }), (error) => error instanceof ApiError && error.status === status && error.message === 'Vui lòng thử lại sau.' && error.retryAfterSeconds === 42)
  }
})
