export function orderDetailId(path: string): number | null {
  const match = /^\/account\/orders\/([1-9]\d*)$/.exec(path)
  if (!match) return null
  const id = Number(match[1])
  return Number.isSafeInteger(id) ? id : null
}

export function orderDetailPath(id: number) {
  if (!Number.isSafeInteger(id) || id < 1) throw new Error('Invalid order ID')
  return `/account/orders/${id}`
}
