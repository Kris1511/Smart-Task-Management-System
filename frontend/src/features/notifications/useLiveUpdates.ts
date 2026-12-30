import { useQueryClient, type QueryClient } from '@tanstack/react-query'
import { useEffect } from 'react'
import { connectLive } from '../../api/live'
import type { AppNotification } from '../../api/types'
import { DEMO_MODE } from '../../config/app'
import { dashboardKey } from '../dashboard/queries'
import { projectsKey } from '../projects/queries'
import { tasksKey } from '../tasks/queries'
import { setLiveConnected } from './liveStatus'
import { notificationsKey, unreadCountKey } from './queries'

/** Several changes in a row, such as moving ten tasks, reload a page once. */
const RELOAD_DELAY_MS = 300
/** Figures over all projects cost the server more, and nobody follows them by the second. */
const FIGURES_INTERVAL_MS = 10_000

/** Runs `action` soon, once for all calls until then, at least `minGapMs` after the last time, and not in a hidden tab. */
function coalesced(action: () => void, delayMs: number, minGapMs = 0) {
  let timer: ReturnType<typeof setTimeout> | undefined
  let lastRun = -Infinity
  let missed = false
  const run = () => {
    timer = undefined
    if (document.hidden) {
      missed = true
      return
    }
    missed = false
    lastRun = Date.now()
    action()
  }
  return {
    request: () => {
      timer ??= setTimeout(run, Math.max(delayMs, lastRun + minGapMs - Date.now()))
    },
    /** The tab can be seen again. */
    catchUp: () => {
      if (missed && !document.hidden) run()
    },
    cancel: () => clearTimeout(timer),
  }
}

function connect(queryClient: QueryClient, onNotification: (notification: AppNotification) => void) {
  const reload = (queryKey: readonly string[]) => void queryClient.invalidateQueries({ queryKey })
  const work = coalesced(() => {
    reload(tasksKey)
    reload(projectsKey)
  }, RELOAD_DELAY_MS)
  const figures = coalesced(() => reload(dashboardKey), RELOAD_DELAY_MS, FIGURES_INTERVAL_MS)
  const onVisible = () => {
    work.catchUp()
    figures.catchUp()
  }
  document.addEventListener('visibilitychange', onVisible)

  /** The count comes with the message; only the lists have to be loaded again. */
  const showCount = (count: number) => {
    queryClient.setQueryData(unreadCountKey, count)
    void queryClient.invalidateQueries({ queryKey: [...notificationsKey, 'list'] })
  }

  let connectedBefore = false
  const live = connectLive({
    onConnected: setLiveConnected,
    onMessage: (message) => {
      switch (message.type) {
        case 'ready':
          showCount(message.unreadCount)
          if (connectedBefore) {
            // Whatever happened during the interruption was not announced.
            work.request()
            figures.request()
          }
          connectedBefore = true
          break
        case 'notification':
          showCount(message.unreadCount)
          onNotification(message.notification)
          // Somebody removed from a project is not told about its changes any more, only this.
          work.request()
          figures.request()
          break
        case 'unread-count':
          showCount(message.unreadCount)
          break
        case 'project-changed':
          work.request()
          figures.request()
          break
      }
    },
  })

  return () => {
    live.close()
    setLiveConnected(false)
    document.removeEventListener('visibilitychange', onVisible)
    work.cancel()
    figures.cancel()
  }
}

/**
 * While a signed-in page is open, notifications arrive at once and lists follow what others change.
 * `onNotification` must keep its identity between renders.
 */
export function useLiveUpdates(onNotification: (notification: AppNotification) => void) {
  const queryClient = useQueryClient()
  useEffect(() => (DEMO_MODE ? undefined : connect(queryClient, onNotification)), [queryClient, onNotification])
}
