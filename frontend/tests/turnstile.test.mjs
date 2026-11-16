import test from 'node:test'
import assert from 'node:assert/strict'
import { createApiClient, ApiError } from '../src/services/api.ts'

test('gửi token Turnstile qua header, giữ nguyên payload đăng nhập', async () => {
  const body = { email: 'test@example.com', password: 'Example123' }
  const client = createApiClient({ getSession: () => null, saveSession: () => {}, transport: async (url, options) => {
    assert.equal(url, '/api/auth/login')
    assert.equal(options.headers['X-Turnstile-Token'], 'test-token')
    assert.deepEqual(JSON.parse(options.body), body)
    return new Response('{}', { headers: { 'Content-Type': 'application/json' } })
  } })
  await client.request('/auth/login', { method: 'POST', auth: false, body, turnstileToken: 'test-token' })
})

test('hiển thị lỗi xác minh thay vì lỗi khóa tài khoản hoặc Google', async () => {
  for (const path of ['/auth/login', '/auth/google', '/auth/register']) {
    for (const status of [400, 403, 503]) {
      const client = createApiClient({ getSession: () => null, saveSession: () => {}, transport: async () => new Response(JSON.stringify({ title: 'Turnstile verification failed', detail: 'Vui lòng xác minh lại.' }), { status, headers: { 'Content-Type': 'application/problem+json' } }) })
      await assert.rejects(client.request(path, { method: 'POST', auth: false, body: {} }), (error) => error instanceof ApiError && error.status === status && error.message === 'Vui lòng xác minh lại.')
    }
  }
})

test('request thông thường không gửi token Turnstile', async () => {
  const client = createApiClient({ getSession: () => null, saveSession: () => {}, transport: async (_, options) => {
    assert.equal(options.headers['X-Turnstile-Token'], undefined)
    return new Response('{}', { headers: { 'Content-Type': 'application/json' } })
  } })
  await client.request('/auth/turnstile/config', { auth: false })
})
