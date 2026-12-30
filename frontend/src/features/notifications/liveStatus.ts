import { useSyncExternalStore } from 'react'

let connected = false
const listeners = new Set<() => void>()

export function setLiveConnected(value: boolean) {
  if (value === connected) return
  connected = value
  listeners.forEach((listener) => listener())
}

const subscribe = (listener: () => void) => {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

/** Whether changes arrive by themselves at the moment. If not, pages ask for them every now and then. */
export const useLiveConnected = () => useSyncExternalStore(subscribe, () => connected)
