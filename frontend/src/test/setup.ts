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
  markNotificationUnread: vi.fn(),
  markAllNotificationsRead: vi.fn(),
  getNotificationPreferences: vi.fn(() => new Promise(() => {})),
  updateNotificationPreferences: vi.fn(),
}))

// The connection for live updates. Tests of it use the real module (vi.importActual) with a WebSocket of their own.
vi.mock('../api/live', () => ({ connectLive: vi.fn(() => ({ close: vi.fn() })) }))

// The same for the timer in the header and for parts of the task page, the task filters and the reports that have their own
// tests.
vi.mock('../api/timeTracking', () => ({
  getRunningTimer: vi.fn(() => Promise.resolve(null)),
  startTimer: vi.fn(),
  stopTimer: vi.fn(),
  getTaskTime: vi.fn(() => Promise.resolve({ estimatedMinutes: null, trackedSeconds: 0, entries: [], canTrack: false })),
  getMyTime: vi.fn(() => new Promise(() => {})),
  addTimeEntry: vi.fn(),
  updateTimeEntry: vi.fn(),
  deleteTimeEntry: vi.fn(),
  fetchTimeReport: vi.fn(() => new Promise(() => {})),
}))
vi.mock('../api/dependencies', () => ({
  getTaskDependencies: vi.fn(() => Promise.resolve({ waitsFor: [], neededBy: [] })),
  addTaskDependency: vi.fn(),
  removeTaskDependency: vi.fn(),
}))
vi.mock('../api/attachments', () => ({
  listAttachments: vi.fn(() => Promise.resolve([])),
  uploadAttachment: vi.fn(),
  deleteAttachment: vi.fn(),
  downloadAttachment: vi.fn(),
}))
vi.mock('../api/team', () => ({
  listTeam: vi.fn(() => Promise.resolve({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0 })),
}))

// findBy*/waitFor wait up to 1 s by default. The first page of a test file is also loaded for the first time, which on a
// very busy machine took more than 5 s once. Assertions are unchanged — this is only how long a test waits for the
// expected element before it gives up.
configure({ asyncUtilTimeout: 15_000 })

// The app shows dates in the language of the user's computer. The tests check exact texts such as "18 December", so they
// use one language everywhere; otherwise they would depend on the computer they run on (a CI runner says "December 18").
const RealDateTimeFormat = Intl.DateTimeFormat
Intl.DateTimeFormat = new Proxy(RealDateTimeFormat, {
  construct: (target, [locales, options]) => new target(locales ?? 'en-IN', options),
  apply: (target, _this, [locales, options]) => target(locales ?? 'en-IN', options),
})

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
