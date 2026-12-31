import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { getSystemStatus } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { ServiceStatus, SystemStatus } from '../../api/types'
import { renderApp } from '../../test/renderApp'
import './SystemPage'

vi.mock('../../api/admin', () => ({ listAudit: vi.fn(), getSystemStatus: vi.fn() }))

const NOW = new Date().toISOString()

function service(name: string, overrides: Partial<ServiceStatus> = {}): ServiceStatus {
  return {
    service: name,
    available: true,
    startedAt: '2026-12-18T09:30:00Z',
    database: { up: true, millis: 2 },
    redis: { up: true, millis: 1 },
    memory: { usedMb: 120, maxMb: 256 },
    outgoingEvents: { waiting: 0, oldestSince: null, failed: 0 },
    jobs: [],
    ...overrides,
  }
}

const HEALTHY: SystemStatus = {
  checkedAt: '2026-12-18T10:00:00Z',
  services: [service('auth-service'), service('project-service'), service('task-service'), service('notification-service', { outgoingEvents: null })],
  email: { configured: true, waiting: 2, sentToday: 14, failedToday: 0, accountSentToday: 5, accountFailedToday: 0 },
  liveConnections: 5,
}

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(getSystemStatus).mockResolvedValue(HEALTHY)
})

function tile(label: string) {
  return within(screen.getByRole('list', { name: 'Overview' })).getByText(label).closest('li') as HTMLElement
}

describe('SystemPage', () => {
  it('shows each service with its database, Redis and events', async () => {
    renderApp('/admin/system', 'ADMIN')
    const card = await screen.findByRole('region', { name: 'Tasks and figures' })
    expect(card).toHaveTextContent('Running')
    expect(card).toHaveTextContent('Answers in 2 ms')
    expect(card).toHaveTextContent('120 of 256 MB')
    expect(tile('Services running')).toHaveTextContent('4 of 4')
    expect(tile('Notifications to email')).toHaveTextContent('Last 24 hours: 14 sent, 0 failed. Codes and links: 5 sent, 0 failed')
    expect(tile('Live connections')).toHaveTextContent('5')
  })

  it('points out what does not work', async () => {
    vi.mocked(getSystemStatus).mockResolvedValue({
      ...HEALTHY,
      services: [
        service('auth-service', { redis: { up: false, millis: null } }),
        service('project-service', {
          available: false,
          startedAt: null,
          database: null,
          redis: null,
          memory: null,
          outgoingEvents: null,
          jobs: null,
        }),
        service('task-service', {
          outgoingEvents: { waiting: 3, oldestSince: NOW, failed: 1 },
          jobs: [
            { name: 'recurring-tasks', lastRunAt: NOW, lastMillis: 12, lastHandled: 4, failingSince: null },
            { name: 'outgoing-events', lastRunAt: NOW, lastMillis: 12, lastHandled: 0, failingSince: NOW },
          ],
        }),
      ],
      email: { configured: false, waiting: 0, sentToday: 0, failedToday: 0, accountSentToday: 0, accountFailedToday: 0 },
    })
    renderApp('/admin/system', 'ADMIN')

    expect(await screen.findByRole('region', { name: 'Accounts and sign-in' })).toHaveTextContent('Needs attention')
    const projects = screen.getByRole('region', { name: 'Projects' })
    expect(projects).toHaveTextContent('Not reachable')
    expect(projects).toHaveTextContent('The service did not answer.')
    const tasks = screen.getByRole('region', { name: 'Tasks and figures' })
    expect(tasks).toHaveTextContent('3, the oldest from just now, 1 given up')
    expect(tasks).toHaveTextContent('Last run just now (4 handled)')
    expect(tasks).toHaveTextContent('Failing since')
    expect(tile('Services running')).toHaveTextContent('2 of 3')
    expect(tile('Events on their way')).toHaveTextContent('1 given up after 3 days')
    expect(tile('Emails')).toHaveTextContent('No mail server is set up')
  })

  it('checks again on request and keeps the last answer if that fails', async () => {
    renderApp('/admin/system', 'ADMIN')
    await screen.findByRole('region', { name: 'Projects' })
    vi.mocked(getSystemStatus).mockRejectedValueOnce(new ApiError(503, 'SERVICE_UNAVAILABLE', 'Not now.'))
    await userEvent.click(screen.getByRole('button', { name: 'Check now' }))
    expect(await screen.findByText(/The last check failed/)).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Projects' })).toBeInTheDocument()
  })

  it('shows an error with retry if there is no answer at all', async () => {
    vi.mocked(getSystemStatus).mockRejectedValueOnce(new ApiError(503, 'SERVICE_UNAVAILABLE', 'Not now.'))
    renderApp('/admin/system', 'ADMIN')
    expect(await screen.findByText('Not now.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: /try again/i }))
    expect(await screen.findByRole('region', { name: 'Projects' })).toBeInTheDocument()
  })
})
