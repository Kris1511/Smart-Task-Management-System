import { useEffect, useState } from 'react'
import { formatClock } from '../../utils/duration'

/** Time since `since`, counting up. */
export function ElapsedClock({ since, className }: { since: string; className?: string }) {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1_000)
    return () => clearInterval(timer)
  }, [])
  return (
    <span role="timer" className={className}>
      {formatClock((now - new Date(since).getTime()) / 1000)}
    </span>
  )
}
