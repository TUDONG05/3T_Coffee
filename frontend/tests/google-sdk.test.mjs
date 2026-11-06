import test from 'node:test'
import assert from 'node:assert/strict'
import { loadGoogleIdentity } from '../src/services/google.ts'

test('SDK Google có thể thử lại sau lỗi tải và các lời gọi dùng chung một lần tải', async (t) => {
  const previousWindow = globalThis.window
  const previousDocument = globalThis.document
  const scripts = []
  class Script extends EventTarget {
    removed = false
    remove() { this.removed = true }
  }
  globalThis.window = {}
  globalThis.document = { createElement: () => new Script(), head: { appendChild: (script) => scripts.push(script) } }
  t.after(() => {
    if (previousWindow === undefined) delete globalThis.window
    else globalThis.window = previousWindow
    if (previousDocument === undefined) delete globalThis.document
    else globalThis.document = previousDocument
  })
  const failed = loadGoogleIdentity()
  const rejection = assert.rejects(failed, /Không tải được Google/)
  scripts[0].dispatchEvent(new Event('error'))
  await rejection
  assert.equal(scripts[0].removed, true)

  const first = loadGoogleIdentity()
  const second = loadGoogleIdentity()
  assert.equal(first, second)
  assert.equal(scripts.length, 2)
  const sdk = { accounts: { id: { initialize() {}, renderButton() {}, cancel() {}, disableAutoSelect() {} } } }
  globalThis.window.google = sdk
  scripts[1].dispatchEvent(new Event('load'))
  assert.equal(await first, sdk)
  assert.equal(await second, sdk)
  assert.equal(await loadGoogleIdentity(), sdk)
})
