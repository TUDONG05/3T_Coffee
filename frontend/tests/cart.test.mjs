import test from 'node:test'
import assert from 'node:assert/strict'
import { cartItemKey, changeCartQuantity, removeCartItem, selectedCartSummary } from '../src/services/cart.ts'

const product = { productId: 1, name: 'Cà phê', price: 25000, imageUrl: null, categoryName: 'Cà phê', quantity: 1 }
const items = [product, { ...product, options: 'Ít đá', quantity: 2 }, { ...product, productId: 2 }]

test('unavailable products remain removable but cannot be checked out or charged', () => {
  const result = selectedCartSummary([{ ...product, available: false }, { ...product, productId: 2 }], new Set())
  assert.equal(result.selectedItems.length, 1)
  assert.equal(result.selectedItems[0].productId, 2)
  assert.equal(result.subtotal, 25000)
  assert.equal(result.productCount, 1)
  assert.equal(selectedCartSummary([{ ...product, available: false }], new Set()).totalAmount, 0)
})

test('chỉ tính tiền dòng được chọn, đếm loại sản phẩm thay vì số lượng', () => {
  const result = selectedCartSummary(items, new Set([cartItemKey(items[2])]))
  assert.equal(result.productCount, 1)
  assert.equal(result.subtotal, 75000)
  assert.equal(result.totalAmount, 90000)
  assert.deepEqual(result.selectedItems, items.slice(0, 2))
})

test('bỏ chọn hết không tính phí; chỉ xóa món đã đặt và giữ món chưa chọn', () => {
  const result = selectedCartSummary(items, new Set(items.map(cartItemKey)))
  assert.equal(result.totalAmount, 0)
  assert.equal(result.shippingFee, 0)
  const selected = selectedCartSummary(items, new Set([cartItemKey(items[1])])).selectedItems
  const remaining = selected.reduce((cart, item) => removeCartItem(cart, item.productId, item.options), items)
  assert.deepEqual(remaining, [items[1]])
  assert.equal(selectedCartSummary([{ ...product, quantity: 8 }], new Set()).shippingFee, 0)
})

test('đổi số lượng chỉ tác động dòng có đúng sản phẩm và ghi chú', () => {
  const result = changeCartQuantity(items, 1, 3, 'Ít đá')
  assert.deepEqual(result.map(item => item.quantity), [1, 3, 1])
  assert.equal(items[1].quantity, 2)
  assert.equal(result.reduce((sum, item) => sum + item.price * item.quantity, 0), 125000)
})

test('xóa một dòng giữ lại cùng món có ghi chú khác', () => {
  assert.deepEqual(removeCartItem(items, 1), [items[1], items[2]])
  assert.deepEqual(removeCartItem(items, 1, 'Ít đá'), [items[0], items[2]])
  assert.deepEqual(changeCartQuantity(items, 1, 0, 'Ít đá'), [items[0], items[2]])
})

test('số lượng giới hạn 99, từ chối số lẻ và giá trị không hữu hạn', () => {
  assert.equal(changeCartQuantity(items, 1, 100)[0].quantity, 99)
  for (const value of [1.5, NaN, Infinity]) assert.equal(changeCartQuantity(items, 1, value), items)
  assert.deepEqual(removeCartItem([product], 1), [])
})
