/**
 * Holds the access token in memory only — never in localStorage/sessionStorage,
 * so it is not readable by injected scripts after a reload.
 * A reload restores the session through the HttpOnly refresh-token cookie (see AuthProvider).
 */
let accessToken: string | null = null

export const tokenStore = {
  get: () => accessToken,
  set: (token: string | null) => {
    accessToken = token
  },
}
