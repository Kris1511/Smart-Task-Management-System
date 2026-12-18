import { lazy, Suspense, type ComponentType } from 'react'
import { Card } from '../components/ui/Card'
import { LoadingState } from '../components/ui/States'

/**
 * Code-splits a page: its module (and libraries only it uses, e.g. charts) loads on first visit,
 * keeping the initial bundle small. Shows `label` in a loading card meanwhile.
 */
export function lazyPage<P extends object>(load: () => Promise<ComponentType<P>>, label: string): ComponentType<P> {
  const Page = lazy(() => load().then((component) => ({ default: component })))
  function LazyPage(props: P) {
    return (
      <Suspense
        fallback={
          <Card>
            <LoadingState label={label} />
          </Card>
        }
      >
        <Page {...props} />
      </Suspense>
    )
  }
  return LazyPage
}
