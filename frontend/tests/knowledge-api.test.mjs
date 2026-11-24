import test from 'node:test'
import assert from 'node:assert/strict'
import { createApiClient } from '../src/services/api.ts'

const user = { id: 1, email: 'admin@example.test', fullName: 'Admin', roles: ['ADMIN'] }
const initial = { accessToken: 'old', refreshToken: 'refresh', expiresIn: 900, user }
const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })

test('multipart is replayed unchanged after refresh without forcing a JSON content type', async () => {
  let session = initial
  const form = new FormData()
  form.append('title', 'Menu')
  form.append('file', new Blob(['Coffee'], { type: 'text/plain' }), 'menu.txt')
  let attempts = 0
  const api = createApiClient({ getSession: () => session, saveSession: value => { session = value }, transport: async (url, options) => {
    if (url === '/api/auth/refresh') return json({ ...initial, accessToken: 'new' })
    attempts++
    assert.equal(options.body, form)
    assert.equal(options.headers['Content-Type'], undefined)
    return attempts === 1 ? json({}, 401) : json({ id: 7, status: 'QUEUED' }, 202)
  } })
  assert.equal((await api.request('/knowledge/documents', { method: 'POST', body: form })).id, 7)
  assert.equal(attempts, 2)
})

test('authenticated file download refreshes then returns a Blob', async () => {
  let session = initial
  const api = createApiClient({ getSession: () => session, saveSession: value => { session = value }, transport: async (url, options) => {
    if (url === '/api/auth/refresh') return json({ ...initial, accessToken: 'new' })
    return options.headers.Authorization === 'Bearer old' ? json({},401) : new Response('coffee document', { headers: { 'Content-Type': 'text/plain' } })
  } })
  const blob = await api.request('/knowledge/documents/7/download', { responseType: 'blob' })
  assert.equal(await blob.text(), 'coffee document')
})

test('a session change while reading a file prevents the download from reaching the next account', async () => {
  let generation = 0
  const response = new Response('private')
  response.blob = async () => { generation++; return new Blob(['private']) }
  const api = createApiClient({ getSession: () => initial, getGeneration: () => generation, saveSession: () => {}, transport: async () => response })
  await assert.rejects(api.request('/knowledge/documents/7/download', { responseType: 'blob' }), /Phiên đăng nhập đã thay đổi/)
})

test('knowledge validation failures retain the backend message without changing other API errors', async () => {
  const api = createApiClient({ getSession: () => initial, saveSession: () => {}, transport: async () => json({ detail: 'Tài liệu đang được xử lý.' },409) })
  await assert.rejects(api.request('/knowledge/documents/7', { method: 'PATCH', body: { title: 'x' } }), /Tài liệu đang được xử lý/)
})
