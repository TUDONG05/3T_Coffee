import test from 'node:test'
import assert from 'node:assert/strict'
import {
  formatCountdown,
  isPaymentExpired,
  isSafeHttpsUrl,
  remainingSeconds,
  resolveQrSource,
  shouldPollPayment,
} from '../src/services/payment.ts'

test('resolveQrSource prefers payOS EMVCo qrCode over vietqrUrl and ignores invalid schemes', () => {
  assert.deepEqual(
    resolveQrSource({ qrCode: '000201010212...', vietqrUrl: 'https://img.vietqr.io/x.png' }),
    { kind: 'emv', value: '000201010212...' }
  )
  assert.deepEqual(
    resolveQrSource({ qrCode: null, vietqrUrl: 'https://img.vietqr.io/x.png' }),
    { kind: 'image', value: 'https://img.vietqr.io/x.png' }
  )
  assert.equal(resolveQrSource({ qrCode: '   ', vietqrUrl: 'javascript:alert(1)' }), null)
  assert.equal(resolveQrSource(null), null)
})

test('isSafeHttpsUrl allows only https URLs for external checkoutUrl', () => {
  assert.equal(isSafeHttpsUrl('https://pay.payos.vn/web/123'), true)
  assert.equal(isSafeHttpsUrl('http://pay.payos.vn/web/123'), false)
  assert.equal(isSafeHttpsUrl('javascript:alert(1)'), false)
  assert.equal(isSafeHttpsUrl(null), false)
})

test('expiry and polling guards stop polling when modal closes, succeeds, or expires', () => {
  const now = 1_700_000_000_000
  const future = new Date(now + 125_000).toISOString()
  const past = new Date(now - 5_000).toISOString()

  assert.equal(remainingSeconds(future, now), 125)
  assert.equal(formatCountdown(125), '02:05')
  assert.equal(isPaymentExpired(future, now), false)
  assert.equal(isPaymentExpired(past, now), true)

  assert.equal(shouldPollPayment(true, 'PENDING', future, now), true)
  assert.equal(shouldPollPayment(false, 'PENDING', future, now), false)
  assert.equal(shouldPollPayment(true, 'SUCCESS', future, now), false)
  assert.equal(shouldPollPayment(true, 'CANCELLED', future, now), false)
  assert.equal(shouldPollPayment(true, 'PENDING', past, now), false)
})
