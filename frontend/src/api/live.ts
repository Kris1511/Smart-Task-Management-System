import { API_BASE_URL } from '../config/app'
import { tokenStore } from '../features/auth/tokenStore'
import { isTemporaryFailure, renewSession } from './client'
import type { AppNotification } from './types'

/** What the server sends; see docs/API_CONTRACTS.md, "Live updates". */
export type LiveMessage =
  | { type: 'ready'; unreadCount: number }
  | { type: 'notification'; notification: AppNotification; unreadCount: number }
  | { type: 'unread-count'; unreadCount: number }
  | { type: 'project-changed'; projectId: number }
  | { type: 'ping' }

export interface LiveHandlers {
  /** Every message except pings. */
  onMessage: (message: LiveMessage) => void
  /** True once the server has accepted the sign-in, false as soon as the connection is gone. */
  onConnected: (connected: boolean) => void
}

/** The server's reasons to end a connection. */
const NOT_SIGNED_IN = 4401
const TOO_MANY_CONNECTIONS = 4429

const FIRST_RETRY_MS = 1_000
const LONGEST_RETRY_MS = 60_000
/** After "too many connections" the page falls back to asking every minute, and tries again only rarely. */
const RETRY_WHEN_REFUSED_MS = 5 * 60_000
/** The server sends a ping every 25 s. Nothing for this long means that the connection is dead. */
const SILENCE_MS = 70_000

function liveUrl(): string {
  const url = new URL(`${API_BASE_URL}/notifications/live`, window.location.href)
  url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
  return url.href
}

/**
 * Keeps one WebSocket to the server open, and opens it again after an interruption. Waits longer after each failed
 * attempt, with a random part, so that a restarted server is not hit by every browser at once. A hidden tab does not
 * renew its session just to stay connected; it reconnects when it is looked at again.
 */
export function connectLive({ onMessage, onConnected }: LiveHandlers): { close: () => void } {
  let socket: WebSocket | null = null
  let failures = 0
  let retryTimer: ReturnType<typeof setTimeout> | undefined
  let silenceTimer: ReturnType<typeof setTimeout> | undefined
  let waitingForToken = false
  let closed = false

  const signIn = () => {
    const token = tokenStore.get()
    if (token && socket?.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ type: 'sign-in', token }))
  }

  const watchForSilence = (current: WebSocket) => {
    clearTimeout(silenceTimer)
    silenceTimer = setTimeout(() => {
      // Closing a dead connection can take minutes, so do not wait for its close event.
      if (socket === current) lost(0)
      current.close()
    }, SILENCE_MS)
  }

  const open = () => {
    clearTimeout(retryTimer)
    retryTimer = undefined
    const current = new WebSocket(liveUrl())
    socket = current
    watchForSilence(current)
    current.onopen = signIn
    current.onmessage = (event) => {
      if (socket !== current) return
      watchForSilence(current)
      const message = JSON.parse(String(event.data)) as LiveMessage
      if (message.type === 'ping') return
      if (message.type === 'ready') {
        failures = 0
        onConnected(true)
      }
      onMessage(message)
    }
    current.onclose = (event) => {
      if (socket === current) lost(event.code)
    }
  }

  const lost = (code: number) => {
    socket = null
    clearTimeout(silenceTimer)
    onConnected(false)
    if (closed) return
    if (code === NOT_SIGNED_IN) {
      void renewThenOpen()
    } else {
      retry(code === TOO_MANY_CONNECTIONS ? RETRY_WHEN_REFUSED_MS : nextDelay())
    }
  }

  const nextDelay = () => {
    const longest = Math.min(LONGEST_RETRY_MS, FIRST_RETRY_MS * 2 ** failures)
    failures++
    return longest * (0.5 + Math.random() / 2)
  }

  const retry = (ms: number) => {
    clearTimeout(retryTimer)
    retryTimer = setTimeout(open, ms)
  }

  const renewThenOpen = async () => {
    if (document.hidden) {
      waitingForToken = true
      return
    }
    waitingForToken = false
    try {
      await renewSession()
    } catch (error) {
      // The session is over: the app shows the sign-in page, which ends this connection for good.
      if (!isTemporaryFailure(error)) return
    }
    // A delay also after success, so that a server that refuses every token is not asked again and again.
    if (!closed && !socket) retry(nextDelay())
  }

  /** The network is back, or somebody looks at the page again: do not wait any longer. */
  const wake = () => {
    if (document.hidden || closed || socket) return
    if (waitingForToken) void renewThenOpen()
    else if (retryTimer !== undefined) {
      failures = 0
      open()
    }
  }

  document.addEventListener('visibilitychange', wake)
  window.addEventListener('online', wake)
  // A new token goes over the open connection, which therefore outlives the old one.
  const stopWatchingToken = tokenStore.subscribe(signIn)
  open()

  return {
    close: () => {
      closed = true
      clearTimeout(retryTimer)
      clearTimeout(silenceTimer)
      document.removeEventListener('visibilitychange', wake)
      window.removeEventListener('online', wake)
      stopWatchingToken()
      const current = socket
      socket = null
      current?.close()
    },
  }
}
