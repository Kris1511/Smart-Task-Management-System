import type { InternalAxiosRequestConfig } from 'axios'
import { afterEach, expect, it, vi } from 'vitest'
import { apiClient } from './client'

// test/setup.ts replaces the module for all other tests.
const { uploadAttachment } = await vi.importActual<typeof import('./attachments')>('./attachments')

const adapter = apiClient.defaults.adapter
afterEach(() => {
  apiClient.defaults.adapter = adapter
})

it('sends a file as it is: as a new one, or in place of another', async () => {
  const sent: InternalAxiosRequestConfig[] = []
  apiClient.defaults.adapter = async (config) => {
    sent.push(config)
    return { data: { id: 1 }, status: 201, statusText: '', headers: {}, config }
  }
  const file = new File(['%PDF-'], 'Größe.pdf')
  await uploadAttachment({ kind: 'tasks', id: 7 }, file)
  await uploadAttachment({ kind: 'projects', id: 3 }, file, { replaces: 9 })

  expect(sent.map((c) => `${c.method} ${c.url}`)).toEqual(['post /tasks/7/attachments', 'put /projects/3/attachments/9'])
  for (const config of sent) {
    // Not turned into JSON, which is what this client sends otherwise.
    expect(config.data).toBeInstanceOf(FormData)
    expect((config.data as FormData).get('file')).toBeInstanceOf(File)
    expect(String(config.headers.getContentType())).not.toContain('json')
    expect(config.timeout).toBeGreaterThan(60_000)
  }
})
