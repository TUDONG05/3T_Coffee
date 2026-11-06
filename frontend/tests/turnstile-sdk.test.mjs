import test from 'node:test'
import assert from 'node:assert/strict'
import { loadTurnstile } from '../src/services/turnstile.ts'

test('SDK Turnstile tải từ Cloudflare, chia sẻ lần tải và cho thử lại sau lỗi', async (t) => {
  const previousWindow = globalThis.window
  const previousDocument = globalThis.document
  const scripts = []
  globalThis.window = {}
  globalThis.document = { createElement: () => ({ remove() { this.removed = true } }), head: { appendChild: (script) => scripts.push(script) } }
  t.after(() => {
    if (previousWindow === undefined) delete globalThis.window
    else globalThis.window = previousWindow
    if (previousDocument === undefined) delete globalThis.document
    else globalThis.document = previousDocument
  })
  const failed = loadTurnstile()
  const rejection = assert.rejects(failed, /Không thể tải bước xác minh/)
  scripts[0].onerror()
  await rejection
  assert.equal(scripts[0].removed, true)
  const first = loadTurnstile()
  assert.equal(first, loadTurnstile())
  assert.equal(scripts.length, 2)
  assert.equal(scripts[1].src, 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit')
  const sdk = { render() {}, remove() {} }
  globalThis.window.turnstile = sdk
  scripts[1].onload()
  assert.equal(await first, sdk)
  assert.equal(await loadTurnstile(), sdk)
})
