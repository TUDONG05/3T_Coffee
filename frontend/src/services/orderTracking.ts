import { ORDER_STATUSES } from './orders.ts'
import type { OrderDetailState } from './orders.ts'

export const ORDER_POLL_INTERVAL = 10000

export function orderProgress(status: string) {
  const stages = ORDER_STATUSES.filter(stage => stage.value !== 'CANCELLED')
  return {
    stages,
    current: stages.findIndex(stage => stage.value === status),
    cancelled: status === 'CANCELLED',
    terminal: status === 'COMPLETED' || status === 'CANCELLED',
  }
}

export function createOrderTracker({ load, getState, isVisible, schedule = (task, delay) => setTimeout(task, delay), unschedule = id => clearTimeout(id) }: {
  load: (background: boolean) => Promise<void>
  getState: () => OrderDetailState
  isVisible: () => boolean
  schedule?: (task: () => Promise<void>, delay: number) => ReturnType<typeof setTimeout>
  unschedule?: (id: ReturnType<typeof setTimeout>) => void
}) {
  let stopped = false
  let inFlight: Promise<void> | null = null
  let timer: ReturnType<typeof setTimeout> | undefined
  function clearTimer() { if (timer !== undefined) { unschedule(timer); timer = undefined } }
  function trackable() {
    const state = getState()
    return !stopped && ![401, 403, 404].includes(state.status ?? 0)
      && (!state.data || !orderProgress(state.data.status).terminal)
  }
  function scheduleNext() {
    if (trackable() && isVisible()) timer = schedule(() => isVisible() ? refresh(true) : Promise.resolve(), ORDER_POLL_INTERVAL)
  }
  function refresh(background: boolean): Promise<void> {
    if (stopped) return Promise.resolve()
    if (inFlight) return inFlight
    clearTimer()
    inFlight = Promise.resolve().then(() => load(background)).finally(() => { inFlight = null; scheduleNext() })
    return inFlight
  }
  return {
    start: () => isVisible() ? refresh(false) : Promise.resolve(),
    visibilityChanged() {
      if (!isVisible()) { clearTimer(); return Promise.resolve() }
      return trackable() ? refresh(true) : Promise.resolve()
    },
    stop() { stopped = true; clearTimer() },
  }
}
