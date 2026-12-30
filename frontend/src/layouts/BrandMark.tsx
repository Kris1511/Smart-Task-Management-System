import { CheckCheck } from 'lucide-react'
import { APP_NAME } from '../config/app'

export function BrandMark({ inverted = false }: { inverted?: boolean }) {
  return (
    <div className="flex items-center gap-2.5">
      <span
        aria-hidden="true"
        className={
          inverted
            ? 'flex h-9 w-9 items-center justify-center rounded-lg bg-white text-black'
            : 'flex h-9 w-9 items-center justify-center rounded-lg bg-brand-500 text-on-brand'
        }
      >
        <CheckCheck className="h-5 w-5" />
      </span>
      <span className={inverted ? 'text-xl font-semibold tracking-tight text-white' : 'text-xl font-semibold tracking-tight text-ink'}>{APP_NAME}</span>
    </div>
  )
}
