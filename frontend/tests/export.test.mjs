import test from 'node:test'
import assert from 'node:assert/strict'
import { asText, fetchAllPages, toCsv } from '../src/services/export.ts'

test('csv quotes commas, quotes and line breaks and keeps the BOM for Excel', () => {
  assert.equal(toCsv([['Tên', 'Ghi chú'], ['Cà phê, đá', 'Nói "ngon"\nlắm']]), '\uFEFFTên,Ghi chú\r\n"Cà phê, đá","Nói ""ngon""\nlắm"')
})

test('text that would run as a spreadsheet formula is neutralised but numbers are untouched', () => {
  assert.equal(toCsv([['=1+1', '+84', -5, null, undefined]]), "\uFEFF'=1+1,'+84,-5,,")
})

test('phone numbers can be forced to stay text', () => {
  assert.equal(asText('0900000000'), '\t0900000000')
  assert.equal(asText(null), '')
})

test('every page is read until the last one', async () => {
  const pages = [[1, 2], [3, 4], [5]]
  const seen = []
  const rows = await fetchAllPages(async (page) => { seen.push(page); return { content: pages[page], totalPages: 3, totalElements: 5 } })
  assert.deepEqual(rows, [1, 2, 3, 4, 5])
  assert.deepEqual(seen, [0, 1, 2])
})
