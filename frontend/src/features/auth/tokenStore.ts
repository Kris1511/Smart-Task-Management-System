/**
 * Holds the access token in memory only — never in localStorage/sessionStorage,
 * so it is not readable by injected scripts after a reload.
 * A reload restores the session through the HttpOnly refresh-token cookie (see AuthProvider).
 */
let accessToken: string | null = null
const listeners = new Set<() => void>()

export const tokenStore = {
  get: () => accessToken,
  set: (token: string | null) => {
    const changed = token !== accessToken
    accessToken = token
    if (changed) listeners.forEach((listener) => listener())
  },
  /** Calls `listener` after every change. Returns a function that ends this. */
  subscribe: (listener: () => void) => {
    listeners.add(listener)
    return () => {
      listeners.delete(listener)
    }
  },
}
