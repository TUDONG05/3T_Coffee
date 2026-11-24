import test from 'node:test'
import assert from 'node:assert/strict'
import { profileValues, validateProfile } from '../src/services/profile.ts'

test('profile length limits match the backend and allow boundary values', () => {
  const valid = { fullName: 'A'.repeat(150), phone: '123456789' + '-'.repeat(21), deliveryAddress: '' }
  assert.deepEqual(validateProfile(valid), { fullName: '', phone: '' })
  assert.ok(validateProfile({ ...valid, fullName: 'A'.repeat(151) }).fullName)
  assert.ok(validateProfile({ ...valid, phone: valid.phone + '-' }).phone)
  assert.deepEqual(validateProfile({ ...valid, fullName: '  Tan  ', phone: '  0348901578  ' }), { fullName: '', phone: '' })
})

test('hồ sơ chuyển các trường tùy chọn trống thành chuỗi để sửa và khôi phục', () => {
  assert.deepEqual(profileValues({ fullName: 'Lê Minh Tân', phone: null, deliveryAddress: null }), {
    fullName: 'Lê Minh Tân', phone: '', deliveryAddress: '',
  })
})

test('từ chối tên chỉ có khoảng trắng và số điện thoại sai', () => {
  const result = validateProfile({ fullName: '   ', phone: '09abc1234567', deliveryAddress: '' })
  assert.ok(result.fullName)
  assert.ok(result.phone)
  for (const phone of ['123', '1234567890123456', '09+12345678']) {
    assert.ok(validateProfile({ fullName: 'Tân', phone, deliveryAddress: '' }).phone)
  }
})

test('chấp nhận số điện thoại trong nước, quốc tế và không bắt buộc nhập số', () => {
  for (const phone of ['', '   ', '0348901578', '+84 348 901 578', '(034) 890-1578']) {
    assert.deepEqual(validateProfile({ fullName: ' Tân ', phone, deliveryAddress: '' }), { fullName: '', phone: '' })
  }
})
