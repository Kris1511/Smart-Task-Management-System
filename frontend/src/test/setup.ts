import '@testing-library/jest-dom/vitest'
import { cleanup, configure } from '@testing-library/react'
import { afterEach } from 'vitest'

afterEach(() => cleanup())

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
