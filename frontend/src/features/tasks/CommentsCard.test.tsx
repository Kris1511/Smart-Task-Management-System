import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { listProjectMembers } from '../../api/projects'
import { addTaskComment, deleteTaskComment, editTaskComment, getTask, listCommentVersions, listTaskComments, listTaskHistory } from '../../api/tasks'
import { testComment, testProjectMember, testTask } from '../../test/fixtures'
import { renderApp } from '../../test/renderApp'
// Pre-load the lazily imported page so tests measure the page, not module loading.
import './TaskDetailPage'

vi.mock('../../api/projects', () => ({ listProjects: vi.fn(), listProjectMembers: vi.fn() }))
vi.mock('../../api/tasks', () => ({
  getTask: vi.fn(),
  listTaskComments: vi.fn(),
  listTaskHistory: vi.fn(),
  addTaskComment: vi.fn(),
  editTaskComment: vi.fn(),
  deleteTaskComment: vi.fn(),
  listCommentVersions: vi.fn(),
}))

const MINE = testComment(1, { author: { id: 3, fullName: 'Test Employee' }, body: 'Started', canEdit: true, canDelete: true })
const OTHER = testComment(2, {
  author: { id: 5, fullName: 'Rosa Lind' },
  body: 'Ask @Tom Berg please',
  mentions: [{ userId: 6, name: 'Tom Berg' }],
  editedAt: '2026-12-03T10:00:00Z',
})

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(getTask).mockResolvedValue(testTask(7, { title: 'Build login page' }))
  vi.mocked(listTaskHistory).mockResolvedValue([])
  vi.mocked(listTaskComments).mockResolvedValue([MINE, OTHER])
  vi.mocked(listProjectMembers).mockResolvedValue([
    testProjectMember(3, 'Test Employee'),
    testProjectMember(5, 'Rosa Lind'),
    testProjectMember(6, 'Tom Berg'),
    testProjectMember(8, 'Tora Gone', { active: false }),
  ])
})

async function openComments() {
  renderApp('/tasks/7', 'EMPLOYEE')
  const card = await screen.findByRole('region', { name: 'Comments' })
  await within(card).findByText('Started')
  return within(card)
}

describe('Comments', () => {
  it('shows names that were mentioned, and controls only where the server allows them', async () => {
    const card = await openComments()
    expect(card.getByText('@Tom Berg')).toHaveClass('font-semibold')
    expect(card.getByRole('button', { name: 'Edit the comment by Test Employee' })).toBeInTheDocument()
    expect(card.queryByRole('button', { name: 'Edit the comment by Rosa Lind' })).not.toBeInTheDocument()
    expect(card.queryByRole('button', { name: 'Delete the comment by Rosa Lind' })).not.toBeInTheDocument()
  })

  it('changes a comment, and keeps the text if that fails', async () => {
    vi.mocked(editTaskComment).mockRejectedValueOnce(new ApiError(409, 'CONFLICT', 'This project is archived.')).mockResolvedValue(MINE)
    const card = await openComments()
    await userEvent.click(card.getByRole('button', { name: 'Edit the comment by Test Employee' }))
    const box = card.getByRole('textbox', { name: 'Edit your comment' })
    expect(box).toHaveValue('Started')
    await userEvent.type(box, ' early')
    await userEvent.click(card.getByRole('button', { name: 'Save' }))
    expect(await card.findByText('This project is archived.')).toBeInTheDocument()
    expect(box).toHaveValue('Started early')

    await userEvent.click(card.getByRole('button', { name: 'Save' }))
    expect(editTaskComment).toHaveBeenLastCalledWith(7, 1, 'Started early')
    await waitFor(() => expect(card.queryByRole('textbox', { name: 'Edit your comment' })).not.toBeInTheDocument())
  })

  it('deletes a comment only after a confirmation', async () => {
    vi.mocked(deleteTaskComment).mockResolvedValue()
    const card = await openComments()
    await userEvent.click(card.getByRole('button', { name: 'Delete the comment by Test Employee' }))
    const dialog = screen.getByRole('dialog', { name: 'Delete this comment?' })
    expect(deleteTaskComment).not.toHaveBeenCalled()
    await userEvent.click(within(dialog).getByRole('button', { name: 'Delete' }))
    await waitFor(() => expect(deleteTaskComment).toHaveBeenCalledWith(7, 1))
  })

  it('shows earlier texts of an edited comment', async () => {
    vi.mocked(listCommentVersions).mockResolvedValue([{ body: 'Ask Tom', writtenAt: '2026-12-02T10:00:00Z' }])
    const card = await openComments()
    await userEvent.click(card.getByRole('button', { name: /Show earlier texts of the comment by Rosa Lind/ }))
    expect(await within(screen.getByRole('dialog', { name: 'Earlier texts' })).findByText('Ask Tom')).toBeInTheDocument()
    expect(listCommentVersions).toHaveBeenCalledWith(7, 2)
  })

  it('offers active colleagues after an @, by keyboard and mouse', async () => {
    vi.mocked(addTaskComment).mockResolvedValue(MINE)
    const card = await openComments()
    const box = card.getByRole('textbox', { name: 'Add a comment' })
    await userEvent.type(box, 'Hi @to')
    const options = within(await card.findByRole('listbox', { name: 'People to mention' }))
    expect(options.getAllByRole('option').map((o) => o.textContent)).toEqual([expect.stringContaining('Tom Berg')])
    await userEvent.keyboard('{Enter}')
    expect(box).toHaveValue('Hi @Tom Berg ')
    expect(card.queryByRole('listbox')).not.toBeInTheDocument()
    expect(addTaskComment).not.toHaveBeenCalled()

    await waitFor(() => expect((box as HTMLTextAreaElement).selectionStart).toBe(13))
    await userEvent.type(box, 'and @')
    // Everybody but oneself.
    const all = within(await card.findByRole('listbox', { name: 'People to mention' }))
    expect(all.getAllByRole('option')).toHaveLength(2)
    await userEvent.click(all.getByRole('option', { name: /Rosa Lind/ }))
    expect(box).toHaveValue('Hi @Tom Berg and @Rosa Lind ')
    await userEvent.click(card.getByRole('button', { name: 'Post comment' }))
    expect(addTaskComment).toHaveBeenCalledWith(7, 'Hi @Tom Berg and @Rosa Lind')
  })
})
