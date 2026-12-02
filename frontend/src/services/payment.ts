import type { PaymentInfo } from '../types.ts'

export type QrSource =
  | { kind: 'emv'; value: string }
  | { kind: 'image'; value: string }
  | null

export function resolveQrSource(paymentInfo: Pick<PaymentInfo, 'qrCode' | 'vietqrUrl'> | null | undefined): QrSource {
  if (!paymentInfo) return null
  const qr = paymentInfo.qrCode?.trim()
  if (qr) return { kind: 'emv', value: qr }
  const img = paymentInfo.vietqrUrl?.trim()
  if (img && /^https?:\/\//i.test(img)) return { kind: 'image', value: img }
  return null
}

export function isSafeHttpsUrl(value: string | null | undefined): value is string {
  return typeof value === 'string' && /^https:\/\//i.test(value.trim())
}

export function remainingSeconds(expiredAt: string | null | undefined, nowMs = Date.now()): number | null {
  if (!expiredAt) return null
  const expMs = Date.parse(expiredAt)
  if (Number.isNaN(expMs)) return null
  return Math.max(0, Math.floor((expMs - nowMs) / 1000))
}

export function isPaymentExpired(expiredAt: string | null | undefined, nowMs = Date.now()): boolean {
  const left = remainingSeconds(expiredAt, nowMs)
  return left !== null && left <= 0
}

export function formatCountdown(totalSeconds: number): string {
  const safe = Math.max(0, Math.floor(totalSeconds))
  const mins = Math.floor(safe / 60)
  const secs = safe % 60
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`
}

export function shouldPollPayment(
  open: boolean,
  status: string | null | undefined,
  expiredAt: string | null | undefined,
  nowMs = Date.now()
): boolean {
  if (!open) return false
  if (status !== 'PENDING') return false
  return !isPaymentExpired(expiredAt, nowMs)
}
