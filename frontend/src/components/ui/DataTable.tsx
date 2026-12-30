import type { ReactNode } from 'react'
import { cn } from '../../utils/cn'

export interface Column<T> {
  key: string
  header: ReactNode
  render: (row: T) => ReactNode
  align?: 'left' | 'right' | 'center'
  /** Use for numeric columns so digits line up. */
  numeric?: boolean
  className?: string
}

/** Plain, accessible table. Horizontal scroll on narrow screens. */
export function DataTable<T>({
  columns,
  rows,
  rowKey,
  caption,
  empty,
  narrow = false,
}: {
  columns: Column<T>[]
  rows: T[]
  rowKey: (row: T) => string | number
  /** Visually hidden caption that names the table for screen readers. */
  caption: string
  empty?: ReactNode
  /** For a few short columns that fit on a phone without scrolling. */
  narrow?: boolean
}) {
  if (rows.length === 0 && empty) return <>{empty}</>

  // `relative` keeps visually-hidden (absolutely positioned) labels inside the scroll area;
  // without it they escape the clip and widen the whole page on mobile.
  return (
    <div className="relative -mx-5 overflow-x-auto px-5">
      <table className={cn('w-full border-collapse text-sm', !narrow && 'min-w-[520px]')}>
        <caption className="sr-only">{caption}</caption>
        <thead>
          <tr className="border-b border-line text-left text-xs font-medium text-ink-muted">
            {columns.map((col) => (
              <th
                key={col.key}
                scope="col"
                className={cn('px-3 py-2 font-medium first:pl-0 last:pr-0', alignClass(col.align), col.className)}
              >
                {col.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={rowKey(row)} className="border-b border-line last:border-0">
              {columns.map((col) => (
                <td
                  key={col.key}
                  className={cn(
                    'px-3 py-3 align-middle first:pl-0 last:pr-0',
                    alignClass(col.align),
                    col.numeric && 'tabular-nums',
                    col.className,
                  )}
                >
                  {col.render(row)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function alignClass(align: Column<unknown>['align']) {
  return align === 'right' ? 'text-right' : align === 'center' ? 'text-center' : 'text-left'
}
