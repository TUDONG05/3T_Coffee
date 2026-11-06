import test from 'node:test'
import assert from 'node:assert/strict'
import { createApiClient } from '../src/services/api.ts'

test('credential Google gửi JSON, không kèm bearer và không tự refresh khi Google từ chối', async () => {
  const calls = []
  const session = { accessToken: 'existing', refreshToken: 'refresh', user: { id: 1 } }
  const api = createApiClient({ getSession: () => session, saveSession: () => { throw new Error('Session must be preserved') }, transport: async (url, options) => {
    calls.push(url)
    assert.equal(options.headers.Authorization, undefined)
    assert.equal(options.credentials, 'same-origin')
    assert.deepEqual(JSON.parse(options.body), { credential: 'signed-google-token' })
    return new Response('{}', { status: 401 })
  } })
  await assert.rejects(api.request('/auth/google', { method: 'POST', auth: false, body: { credential: 'signed-google-token' } }), /Google/)
  assert.deepEqual(calls, ['/api/auth/google'])
})

test('trùng email Google hướng dẫn đăng nhập bằng mật khẩu', async () => {
  const api = createApiClient({ getSession: () => null, saveSession: () => {}, transport: async () => new Response('{}', { status: 409 }) })
  await assert.rejects(api.request('/auth/google', { method: 'POST', auth: false, body: {} }), /đăng nhập bằng mật khẩu/)
})

test('Google bị tắt trả thông báo riêng, không báo email hoặc mật khẩu sai', async () => {
  const api = createApiClient({ getSession: () => null, saveSession: () => {}, transport: async () => new Response('{}', { status: 503 }) })
  await assert.rejects(api.request('/auth/google/challenge', { method: 'POST', auth: false, body: {} }), /Google/)
})
