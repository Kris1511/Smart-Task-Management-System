/** Dashboard, team, analytics and report queries live under this key; task and project writes invalidate it. */
export const dashboardKey = ['dashboard'] as const

export const dashboardQueryKey = (timeZone: string) => [...dashboardKey, 'summary', timeZone] as const
