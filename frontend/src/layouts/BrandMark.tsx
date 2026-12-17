import { CheckCheck } from 'lucide-react'
import { APP_NAME } from '../config/app'

export function BrandMark({ inverted = false }: { inverted?: boolean }) {
  return (
    <div className="flex items-center gap-2.5">
      <span
        aria-hidden="true"
        className={
          inverted
            ? 'flex h-9 w-9 items-center justify-center rounded-xl bg-white text-brand-600'
            : 'flex h-9 w-9 items-center justify-center rounded-xl bg-brand-500 text-white'
        }
      >
        <CheckCheck className="h-5 w-5" />
      </span>
      <span className={inverted ? 'text-lg font-semibold text-white' : 'text-lg font-semibold text-ink'}>{APP_NAME}</span>
    </div>
  )
}
