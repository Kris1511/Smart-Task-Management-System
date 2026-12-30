import { expect, test } from '@playwright/test'
import { ADMIN, apiAs, signIn } from './support.ts'

/*
 * run-e2e.ps1 stops Redis before this file runs: TaskFlow must keep working from MySQL alone, with the right figures.
 */
test('without Redis, pages open and figures follow every change', async ({ page, request }) => {
  const api = await apiAs(request, ADMIN)
  const project = JSON.parse((await api('POST', '/api/projects', { name: 'Without a cache' })).text) as { id: number }

  for (const [count, title] of ['First', 'Second'].entries()) {
    expect((await api('POST', '/api/tasks', { projectId: project.id, title })).status).toBe(201)
    const progress = JSON.parse((await api('GET', `/api/tasks/progress?projectIds=${project.id}`)).text) as { total: number }[]
    expect(progress[0].total).toBe(count + 1)
  }

  await signIn(page, ADMIN)
  const [first, second] = [await api('GET', '/api/dashboard/summary'), await api('GET', '/api/dashboard/summary')]
  expect([first.status, second.status]).toEqual([200, 200])
  expect(second.text, 'computed each time').not.toBe(first.text)
  await page.goto(`/projects/${project.id}`)
  await expect(page.getByRole('heading', { level: 1, name: 'Without a cache' })).toBeVisible()
})
