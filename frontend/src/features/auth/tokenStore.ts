/**
 * Holds the access token in memory only — never in localStorage/sessionStorage,
 * so it is not readable by injected scripts after a reload.
 * Phase 3 adds an HttpOnly refresh-token cookie so sessions survive a page reload.
 */
let accessToken: string | null = null

export const tokenStore = {
  get: () => accessToken,
  set: (token: string | null) => {
    accessToken = token
  },
}
