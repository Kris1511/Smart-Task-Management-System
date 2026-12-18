import '@testing-library/jest-dom/vitest'
import { cleanup, configure } from '@testing-library/react'
import { afterEach, vi } from 'vitest'

afterEach(() => cleanup())

// The header's bell asks for the unread count on every signed-in page. Without this every app-shell
// test would send a real HTTP request. Tests about notifications override these with vi.mocked(...).
vi.mock('../api/notifications', () => ({
  listNotifications: vi.fn(() => Promise.resolve({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })),
  getUnreadNotificationCount: vi.fn(() => Promise.resolve(0)),
  markNotificationRead: vi.fn(),
  markAllNotificationsRead: vi.fn(),
  getNotificationPreferences: vi.fn(() => new Promise(() => {})),
  updateNotificationPreferences: vi.fn(),
}))

// findBy*/waitFor wait up to 1 s by default. Navigating to a new page renders the whole app shell,
// which on a saturated 4-core machine (four test workers) can take longer. Assertions are unchanged —
// this is only how long a test waits for the expected element to appear.
configure({ asyncUtilTimeout: 5_000 })

// jsdom does not implement <dialog> modal methods.
if (typeof HTMLDialogElement !== 'undefined') {
  HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) {
    this.setAttribute('open', '')
  }
  HTMLDialogElement.prototype.close ??= function (this: HTMLDialogElement) {
    this.removeAttribute('open')
  }
}

// jsdom has no ResizeObserver; Recharts' ResponsiveContainer needs one. Charts then render at their
// `initialDimension`.
globalThis.ResizeObserver ??= class {
  observe() {}
  unobserve() {}
  disconnect() {}
}
