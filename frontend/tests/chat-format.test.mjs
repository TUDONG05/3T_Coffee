import test from 'node:test'
import assert from 'node:assert/strict'
import { formatChatAnswer, splitBold } from '../src/services/chatFormatting.ts'

test('inline drink list displays one item per line without changing names or prices', () => {
  assert.equal(formatChatAnswer('Quán có các loại sau: Cà Phê Sữa Đá (10.000đ), Cà Phê Đen Đá (29.000đ) và Latte (55.000đ).'),
    'Quán có các loại sau:\n\n• Cà Phê Sữa Đá — 10.000đ\n• Cà Phê Đen Đá — 29.000đ\n• Latte — 55.000đ')
})

test('a single price, ordinary prose and existing line breaks remain unchanged', () => {
  for (const text of ['Cà phê có giá 29.000đ.', 'Latte (55.000đ) đang được bán.', 'Bạn muốn uống gì?', 'Các món:\n• Latte (55.000đ)\n• Mocha (59.000đ)'])
    assert.equal(formatChatAnswer(text), text)
})

test('bold markers become bold segments and never leave asterisks behind', () => {
  assert.deepEqual(splitBold('Doanh thu là **208.000đ** (3/13 đơn).'),
    [{ text: 'Doanh thu là ', bold: false }, { text: '208.000đ', bold: true }, { text: ' (3/13 đơn).', bold: false }])
  assert.deepEqual(splitBold('Không có gì đặc biệt'), [{ text: 'Không có gì đặc biệt', bold: false }])
  assert.equal(splitBold('Thừa **dấu và **a** b').map(part => part.text).join('').includes('*'), false)
  assert.deepEqual(splitBold('<b>x</b> **y**'), [{ text: '<b>x</b> ', bold: false }, { text: 'y', bold: true }])
})
