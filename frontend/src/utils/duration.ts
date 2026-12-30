/** 12000 → "3 h 20 min", 40 → "< 1 min". */
export function formatDuration(seconds: number): string {
  if (seconds > 0 && seconds < 60) return '< 1 min'
  const minutes = Math.round(seconds / 60)
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  if (hours === 0) return `${rest} min`
  return rest === 0 ? `${hours} h` : `${hours} h ${rest} min`
}

export function formatMinutes(minutes: number): string {
  return formatDuration(minutes * 60)
}

/** 3725 → "1:02:05", for a running timer. */
export function formatClock(seconds: number): string {
  const whole = Math.max(0, Math.floor(seconds))
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${Math.floor(whole / 3600)}:${pad(Math.floor(whole / 60) % 60)}:${pad(whole % 60)}`
}

// --- estimates: typed in hours, stored in minutes -----------------------------------------------

/** 1000 hours, like the server. */
export const MAX_ESTIMATE_HOURS = 1000

/** 90 → "1.5"; two decimals are enough to get the same minutes back. */
export function minutesToHoursText(minutes: number | null | undefined): string {
  return minutes == null ? '' : String(Math.round((minutes / 60) * 100) / 100)
}

/** "1.5" → 90, "" → null. */
export function hoursTextToMinutes(text: string): number | null {
  return text.trim() === '' ? null : Math.round(Number(text) * 60)
}

/** An error message, or undefined if the text is empty or a valid estimate. */
export function validateHours(text: string): string | undefined {
  if (text.trim() === '') return undefined
  const minutes = hoursTextToMinutes(text)
  if (minutes === null || !Number.isFinite(minutes) || minutes < 1) return 'Enter the hours as a number, e.g. 1.5.'
  return minutes > MAX_ESTIMATE_HOURS * 60 ? `The estimate can be at most ${MAX_ESTIMATE_HOURS} hours.` : undefined
}
