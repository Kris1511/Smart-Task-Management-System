import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenStore } from '../features/auth/tokenStore'
import { ApiError, renewSession } from './client'
import type { LiveHandlers } from './live'

vi.mock('./client', async (original) => ({ ...(await original<typeof import('./client')>()), renewSession: vi.fn() }))
// test/setup.ts replaces the module for all other tests.
const { connectLive } = await vi.importActual<typeof import('./live')>('./live')

/** Stands in for the browser's WebSocket; the test plays the server. */
class FakeSocket {
  static OPEN = 1
  static all: FakeSocket[] = []
  readyState = 0
  sent: unknown[] = []
  onopen: (() => void) | null = null
  onmessage: ((event: { data: string }) => void) | null = null
  onclose: ((event: { code: number }) => void) | null = null
  readonly url: string
  constructor(url: string) {
    this.url = url
    FakeSocket.all.push(this)
  }
  send(text: string) {
    this.sent.push(JSON.parse(text))
  }
  close = vi.fn()
  accept() {
    this.readyState = 1
    this.onopen?.()
  }
  say(message: object) {
    this.onmessage?.({ data: JSON.stringify(message) })
  }
  end(code: number) {
    this.readyState = 3
    this.onclose?.({ code })
  }
}

const latest = () => FakeSocket.all[FakeSocket.all.length - 1]
const setHidden = (hidden: boolean) => {
  vi.spyOn(document, 'hidden', 'get').mockReturnValue(hidden)
  document.dispatchEvent(new Event('visibilitychange'))
}

let handlers: { onMessage: ReturnType<typeof vi.fn<LiveHandlers['onMessage']>>; onConnected: ReturnType<typeof vi.fn<LiveHandlers['onConnected']>> }
let live: { close: () => void }

beforeEach(() => {
  vi.useFakeTimers()
  vi.stubGlobal('WebSocket', FakeSocket)
  vi.mocked(renewSession).mockReset()
  FakeSocket.all = []
  tokenStore.set('token-1')
  handlers = { onMessage: vi.fn<LiveHandlers['onMessage']>(), onConnected: vi.fn<LiveHandlers['onConnected']>() }
  live = connectLive(handlers)
})

afterEach(() => {
  live.close()
  tokenStore.set(null)
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

describe('connectLive', () => {
  it('signs in with the token inside the connection, never in the address', () => {
    expect(latest().url).toBe('ws://localhost:3000/api/notifications/live')
    latest().accept()
    expect(latest().sent).toEqual([{ type: 'sign-in', token: 'token-1' }])
    expect(handlers.onConnected).not.toHaveBeenCalled()

    latest().say({ type: 'ready', unreadCount: 2 })
    latest().say({ type: 'ping' })
    latest().say({ type: 'project-changed', projectId: 4 })
    expect(handlers.onConnected).toHaveBeenLastCalledWith(true)
    expect(handlers.onMessage.mock.calls.map(([message]) => message.type)).toEqual(['ready', 'project-changed'])
  })

  it('sends a new token over the open connection', () => {
    latest().accept()
    tokenStore.set('token-2')
    expect(latest().sent.at(-1)).toEqual({ type: 'sign-in', token: 'token-2' })
    expect(FakeSocket.all).toHaveLength(1)
  })

  it('comes back after an interruption, waiting longer after each failure', () => {
    latest().accept()
    latest().say({ type: 'ready', unreadCount: 0 })
    latest().end(1006)
    expect(handlers.onConnected).toHaveBeenLastCalledWith(false)

    // The nth pause is at most 1, 2, 4 … seconds and at least half of that.
    for (const longest of [1_000, 2_000, 4_000]) {
      const before = FakeSocket.all.length
      vi.advanceTimersByTime(longest / 2 - 1)
      expect(FakeSocket.all).toHaveLength(before)
      vi.advanceTimersByTime(longest / 2 + 1)
      expect(FakeSocket.all).toHaveLength(before + 1)
      latest().end(1006)
    }
    for (let i = 0; i < 20; i++) {
      vi.advanceTimersByTime(60_000)
      latest().end(1006)
    }
    const before = FakeSocket.all.length
    vi.advanceTimersByTime(60_000)
    expect(FakeSocket.all).toHaveLength(before + 1) // never longer than a minute
  })

  it('treats a silent connection as dead', () => {
    latest().accept()
    latest().say({ type: 'ready', unreadCount: 0 })
    vi.advanceTimersByTime(60_000)
    latest().say({ type: 'ping' })
    vi.advanceTimersByTime(60_000)
    expect(FakeSocket.all).toHaveLength(1)
    vi.advanceTimersByTime(12_000)
    expect(FakeSocket.all[0].close).toHaveBeenCalled()
    expect(FakeSocket.all).toHaveLength(2)
  })

  it('renews the session when the token has expired, and reconnects', async () => {
    vi.mocked(renewSession).mockResolvedValue({} as never)
    latest().accept()
    latest().end(4401)
    await vi.advanceTimersByTimeAsync(1_000)
    expect(renewSession).toHaveBeenCalledTimes(1)
    expect(FakeSocket.all).toHaveLength(2)
  })

  it('stops when the session is over, but not when the server is only out of reach', async () => {
    vi.mocked(renewSession).mockRejectedValueOnce(new ApiError(503, 'SERVICE_UNAVAILABLE', ''))
    latest().end(4401)
    await vi.advanceTimersByTimeAsync(1_000)
    expect(FakeSocket.all).toHaveLength(2)

    vi.mocked(renewSession).mockRejectedValueOnce(new ApiError(401, 'UNAUTHORIZED', ''))
    latest().end(4401)
    await vi.advanceTimersByTimeAsync(10 * 60_000)
    expect(FakeSocket.all).toHaveLength(2)
  })

  it('does not renew the session for a hidden tab until it is looked at', async () => {
    vi.mocked(renewSession).mockResolvedValue({} as never)
    setHidden(true)
    latest().end(4401)
    await vi.advanceTimersByTimeAsync(10 * 60_000)
    expect(renewSession).not.toHaveBeenCalled()
    setHidden(false)
    await vi.advanceTimersByTimeAsync(1_000)
    expect(renewSession).toHaveBeenCalledTimes(1)
    expect(FakeSocket.all).toHaveLength(2)
  })

  it('connects at once when the network is back', () => {
    for (let i = 0; i < 8; i++) {
      latest().end(1006)
      vi.advanceTimersByTime(60_000)
    }
    latest().end(1006)
    const before = FakeSocket.all.length
    window.dispatchEvent(new Event('online'))
    expect(FakeSocket.all).toHaveLength(before + 1)
  })

  it('leaves the server alone for minutes after "too many connections"', () => {
    latest().end(4429)
    vi.advanceTimersByTime(4 * 60_000)
    expect(FakeSocket.all).toHaveLength(1)
    vi.advanceTimersByTime(60_000)
    expect(FakeSocket.all).toHaveLength(2)
  })

  it('stays closed after close()', () => {
    const socket = latest()
    live.close()
    expect(socket.close).toHaveBeenCalled()
    socket.end(1000)
    window.dispatchEvent(new Event('online'))
    vi.advanceTimersByTime(10 * 60_000)
    expect(FakeSocket.all).toHaveLength(1)
  })
})
