import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { deleteAttachment, downloadAttachment, listAttachments, uploadAttachment } from '../../api/attachments'
import { ApiError } from '../../api/client'
import { testAttachment } from '../../test/fixtures'
import { saveFile } from '../../utils/saveFile'
import { fileProblem, formatBytes } from './fileRules'
import { FilesCard } from './FilesCard'

// api/attachments is mocked for every test in test/setup.ts; these tests set its answers.
vi.mock('../../utils/saveFile', () => ({ saveFile: vi.fn() }))

const OWNER = { kind: 'tasks', id: 7 } as const

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(listAttachments).mockResolvedValue([
    testAttachment(1, { fileName: 'Plan.pdf', size: 3_600_000 }),
    testAttachment(2, { fileName: 'Costs.xlsx', type: 'XLSX', canChange: false }),
  ])
})

function show(canAdd = true) {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <FilesCard owner={OWNER} canAdd={canAdd} />
    </QueryClientProvider>,
  )
}

const file = (name: string, content = 'x') => new File([content], name)
/** Without the file dialog's own filter, which people can switch off. */
const choose = (...files: File[]) => userEvent.setup({ applyAccept: false }).upload(screen.getByLabelText('Choose files'), files)

describe('FilesCard', () => {
  it('lists files, and offers changes only where the server allows them', async () => {
    show()
    const [plan, costs] = await screen.findAllByRole('listitem')
    expect(plan).toHaveTextContent(/Plan\.pdf.*PDF · 3\.4 MB · Test Manager/)
    expect(within(plan).getByRole('button', { name: 'Replace Plan.pdf' })).toBeInTheDocument()
    expect(costs).toHaveTextContent('Excel · 2 KB')
    expect(within(costs).getAllByRole('button').map((b) => b.getAttribute('aria-label'))).toEqual(['Download Costs.xlsx'])
  })

  it('uploads good files and says what is wrong with the others', async () => {
    vi.mocked(uploadAttachment).mockResolvedValueOnce(testAttachment(3)).mockRejectedValueOnce(new ApiError(400, 'BAD_REQUEST', 'Not a valid PNG file.'))
    show()
    await screen.findByText('Plan.pdf')
    await userEvent.click(screen.getByRole('button', { name: 'Add files' }))
    await choose(file('a.pdf'), file('page.html'), file('fake.png'))

    await waitFor(() => expect(uploadAttachment).toHaveBeenCalledTimes(2))
    expect(uploadAttachment).toHaveBeenCalledWith(OWNER, expect.objectContaining({ name: 'a.pdf' }), expect.objectContaining({ replaces: undefined }))
    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('“page.html” cannot be added.')
    expect(alert).toHaveTextContent('“fake.png”: Not a valid PNG file.')
    expect(screen.queryByRole('progressbar')).not.toBeInTheDocument()
  })

  it('shows how far an upload is', async () => {
    vi.mocked(uploadAttachment).mockImplementation((_owner, _file, options) => {
      options?.onProgress?.(0.4)
      return new Promise(() => {})
    })
    show()
    await screen.findByText('Plan.pdf')
    await choose(file('a.pdf'))
    expect(await screen.findByRole('progressbar', { name: 'Uploading a.pdf' })).toHaveValue(0.4)
    expect(screen.getByRole('button', { name: 'Add files' })).toBeDisabled()
  })

  it('replaces a file by a new one', async () => {
    vi.mocked(uploadAttachment).mockResolvedValue(testAttachment(1))
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'Replace Plan.pdf' }))
    await choose(file('Plan 2.pdf'))
    await waitFor(() => expect(uploadAttachment).toHaveBeenCalledWith(OWNER, expect.anything(), expect.objectContaining({ replaces: 1 })))
  })

  it('downloads under the real name and reports a missing file', async () => {
    const blob = new Blob(['x'])
    vi.mocked(downloadAttachment).mockResolvedValueOnce(blob).mockRejectedValueOnce(new ApiError(404, 'NOT_FOUND', 'The file was not found.'))
    show()
    const button = await screen.findByRole('button', { name: 'Download Plan.pdf' })
    await userEvent.click(button)
    await waitFor(() => expect(saveFile).toHaveBeenCalledWith(blob, 'Plan.pdf'))
    await userEvent.click(button)
    expect(await screen.findByRole('alert')).toHaveTextContent('“Plan.pdf”: The file was not found.')
  })

  it('deletes only after a confirmation', async () => {
    vi.mocked(deleteAttachment).mockResolvedValue()
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'Delete Plan.pdf' }))
    expect(deleteAttachment).not.toHaveBeenCalled()
    await userEvent.click(within(screen.getByRole('dialog', { name: 'Delete "Plan.pdf"?' })).getByRole('button', { name: 'Delete' }))
    await waitFor(() => expect(deleteAttachment).toHaveBeenCalledWith(OWNER, 1))
  })

  it('is read-only in an archived project, and has empty and error states', async () => {
    vi.mocked(listAttachments).mockResolvedValueOnce([]).mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', 'Broken.'))
    show(false)
    expect(await screen.findByText('No files yet.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Add files' })).not.toBeInTheDocument()
    show()
    expect(await screen.findByText('Could not load the files')).toBeInTheDocument()
  })
})

it('checks files before they are sent', () => {
  const sized = (name: string, size: number) => Object.defineProperty(file(name), 'size', { value: size })
  expect(fileProblem(sized('Plan.PDF', 10 * 1024 * 1024))).toBeNull()
  expect(fileProblem(sized('photo.jpeg', 5))).toBeNull()
  expect(fileProblem(sized('Plan.pdf', 10 * 1024 * 1024 + 1))).toMatch(/too large/)
  expect(fileProblem(sized('Plan.pdf', 0))).toMatch(/empty/)
  expect(fileProblem(sized('pdf', 5))).toMatch(/cannot be added/)
  expect(fileProblem(sized('a.pdf.exe', 5))).toMatch(/cannot be added/)
  expect([500, 2048, 3_600_000].map(formatBytes)).toEqual(['500 bytes', '2 KB', '3.4 MB'])
})
