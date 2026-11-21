type SubmissionStorage = Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>
const memoryKeys = new Map<string, string>()

export interface CheckoutSubmission { key: string, complete: () => void }

// Store only a payload fingerprint and random request key, never delivery details.
export async function prepareCheckoutSubmission(userId: number, payload: unknown, storage?: SubmissionStorage): Promise<CheckoutSubmission> {
  const bytes = new TextEncoder().encode(JSON.stringify(payload))
  const digest = await crypto.subtle.digest('SHA-256', bytes)
  const fingerprint = Array.from(new Uint8Array(digest), value => value.toString(16).padStart(2, '0')).join('')
  const slot = `3t-order-request:${userId}:${fingerprint}`
  let store = storage
  if (!store) { try { store = globalThis.localStorage } catch { /* Use memory when storage is disabled. */ } }
  let key = memoryKeys.get(slot)
  try { key = store?.getItem(slot) || key } catch { /* Retain in-memory retry keys. */ }
  key ||= crypto.randomUUID()
  memoryKeys.set(slot, key)
  try { store?.setItem(slot, key) } catch { /* Requests still work without persistence. */ }
  const requestKey = key
  return {
    key: requestKey,
    complete() {
      memoryKeys.delete(slot)
      try { if (store?.getItem(slot) === requestKey) store.removeItem(slot) } catch { /* Ignore unavailable storage. */ }
    },
  }
}
