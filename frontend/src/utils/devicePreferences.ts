import { useSyncExternalStore } from 'react'

/**
 * Display preferences kept in this browser only (nothing sensitive, no permissions). Account-level
 * settings such as notifications are stored on the server instead.
 */

/** 0 = Sunday, 1 = Monday (JavaScript `Date.getDay()` numbering). */
export type WeekStart = 0 | 1

const WEEK_START_KEY = 'taskflow.weekStart'
const listeners = new Set<() => void>()
/** Used when localStorage is unavailable (e.g. blocked), so a choice still applies until reload. */
let memoryWeekStart: WeekStart | null = null

function localeWeekStart(): WeekStart {
  try {
    const locale = new Intl.Locale(navigator.language) as Intl.Locale & {
      getWeekInfo?: () => { firstDay: number }
      weekInfo?: { firstDay: number }
    }
    const firstDay = locale.getWeekInfo?.().firstDay ?? locale.weekInfo?.firstDay
    return firstDay === 7 ? 0 : 1 // Intl numbers Sunday as 7
  } catch {
    return 1
  }
}

export function getWeekStart(): WeekStart {
  if (memoryWeekStart !== null) return memoryWeekStart
  try {
    const stored = localStorage.getItem(WEEK_START_KEY)
    if (stored === '0' || stored === '1') return Number(stored) as WeekStart
  } catch {
    // Storage blocked (private mode): fall back to the locale.
  }
  return localeWeekStart()
}

export function setWeekStart(value: WeekStart) {
  try {
    localStorage.setItem(WEEK_START_KEY, String(value))
    memoryWeekStart = null
  } catch {
    memoryWeekStart = value // not persisted, but applied until the page is reloaded
  }
  listeners.forEach((notify) => notify())
}

function subscribe(listener: () => void) {
  listeners.add(listener)
  const onStorage = (e: StorageEvent) => {
    if (e.key === WEEK_START_KEY) listener()
  }
  window.addEventListener('storage', onStorage)
  return () => {
    listeners.delete(listener)
    window.removeEventListener('storage', onStorage)
  }
}

export function useWeekStart(): WeekStart {
  return useSyncExternalStore(subscribe, getWeekStart, () => 1)
}
