import test from 'node:test'
import assert from 'node:assert/strict'
import { prepareKnowledgeFiles, uploadKnowledgeFiles } from '../src/services/knowledgeUpload.ts'

const file = (name, size = 20) => ({ name, size })

test('multiple selection validates each file independently', () => {
  const entries = prepareKnowledgeFiles([file('menu.pdf'), file('empty.txt', 0), file('photo.png'), file('large.docx', 10 * 1024 * 1024 + 1)])
  assert.deepEqual(entries.map(entry => entry.status), ['waiting', 'invalid', 'invalid', 'invalid'])
  assert.throws(() => prepareKnowledgeFiles(Array.from({ length: 21 }, () => file('a.txt'))), /20/)
})

test('a failed file does not stop the rest, and retry does not resend successful files', async () => {
  const entries = prepareKnowledgeFiles([file('one.txt'), file('two.txt'), file('three.txt')])
  const calls = []
  let active = 0
  let failed = false
  const upload = async f => {
    assert.equal(active++, 0)
    calls.push(f.name)
    active--
    if (f.name === 'two.txt' && !failed) { failed = true; throw new Error('Temporary error') }
  }
  const first = await uploadKnowledgeFiles(entries, upload, () => true, () => {})
  assert.deepEqual(first.map(entry => entry.status), ['uploaded', 'failed', 'uploaded'])
  const retry = await uploadKnowledgeFiles(first, upload, () => true, () => {})
  assert.deepEqual(calls, ['one.txt', 'two.txt', 'three.txt', 'two.txt'])
  assert.ok(retry.every(entry => entry.status === 'uploaded'))
})

test('account change or authorization failure stops remaining uploads', async () => {
  const entries = prepareKnowledgeFiles([file('one.txt'), file('two.txt')])
  let current = true
  const calls = []
  await uploadKnowledgeFiles(entries, async f => { calls.push(f.name); current = false }, () => current, () => {})
  assert.deepEqual(calls, ['one.txt'])
  calls.length = 0
  await uploadKnowledgeFiles(entries, async f => { calls.push(f.name); throw Object.assign(new Error('Forbidden'), { status: 403 }) }, () => true, () => {})
  assert.deepEqual(calls, ['one.txt'])
})
