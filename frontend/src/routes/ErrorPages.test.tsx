import { render, screen } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { RouteErrorPage } from './ErrorPages'

beforeEach(() => {
  vi.spyOn(console, 'error').mockImplementation(() => {}) // React and the router log the error, as they should
})
afterEach(() => vi.restoreAllMocks())

function showFailure(message: string) {
  const Broken = () => {
    throw new Error(message)
  }
  const router = createMemoryRouter([{ path: '/', errorElement: <RouteErrorPage standalone />, element: <Broken /> }])
  render(<RouterProvider router={router} />)
}

describe('RouteErrorPage', () => {
  it('says in plain words that a page failed, without technical details', () => {
    showFailure("Cannot read properties of undefined (reading 'x')")
    expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong on this page')
    expect(screen.queryByText(/undefined/)).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Reload page' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Back to dashboard' })).toHaveAttribute('href', '/dashboard')
  })

  it('explains a part that is missing after an update', () => {
    showFailure('Failed to fetch dynamically imported module: http://localhost/assets/TasksPage-abc.js')
    expect(screen.getByRole('alert')).toHaveTextContent('TaskFlow may have been updated')
  })
})
