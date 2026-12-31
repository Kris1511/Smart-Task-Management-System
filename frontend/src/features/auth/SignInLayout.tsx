import { BarChart3, Bell, CheckCircle2, FolderKanban } from 'lucide-react'
import type { ReactNode } from 'react'
import { BrandMark } from '../../layouts/BrandMark'

/** The pages for people who are not signed in: a form on the left, on wide screens an introduction beside it. */
export function SignInLayout({ title, description, children }: { title: string; description: ReactNode; children: ReactNode }) {
  return (
    <div className="flex min-h-full items-center p-3 sm:p-6">
      <div className="mx-auto grid w-full max-w-6xl animate-rise gap-5 lg:min-h-[min(44rem,calc(100vh-3rem))] lg:grid-cols-2">
        <main className="stagger flex flex-col justify-center rounded-card bg-surface px-6 py-12 shadow-card sm:px-12">
          <BrandMark />
          <h1 className="mt-10 animate-rise text-3xl font-semibold tracking-tight">{title}</h1>
          <p className="mt-2 animate-rise text-sm text-ink-muted">{description}</p>
          {children}
        </main>

        {/* Product introduction panel */}
        <aside className="tone-dark relative isolate hidden flex-col overflow-hidden rounded-card p-12 shadow-card lg:flex">
          <PanelArt />
          <BrandMark inverted />
          <div className="mt-auto mb-12">
            <h2 className="text-3xl leading-tight font-semibold tracking-tight xl:text-4xl">Plan projects, assign work and see progress in one place.</h2>
            <ul className="stagger mt-8 flex flex-col gap-4 text-sm text-white/90">
              <Feature icon={<FolderKanban className="h-5 w-5" />} text="Projects with clear owners and team membership" />
              <Feature icon={<CheckCircle2 className="h-5 w-5" />} text="Tasks with priorities, due dates and a simple status workflow" />
              <Feature icon={<BarChart3 className="h-5 w-5" />} text="Dashboards for progress, overdue work and team workload" />
              <Feature icon={<Bell className="h-5 w-5" />} text="Notifications when work is assigned or updated" />
            </ul>
          </div>
          <p className="text-xs text-white/70">Access is based on your role. Contact an administrator for an account.</p>
        </aside>
      </div>
    </div>
  )
}

/** Something that concerns the whole form. */
export function FormAlert({ id, message }: { id?: string; message: string | null }) {
  if (!message) return null
  return (
    <div id={id} role="alert" className="animate-pop rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
      {message}
    </div>
  )
}

/** Rings that turn into place and a line that draws itself, behind the text of the dark panel. Decoration, not data. */
function PanelArt() {
  return (
    <div aria-hidden="true" className="absolute inset-0 -z-10">
      <div className="panel-rings absolute -top-10 -right-8 h-56 w-56">
        <Ring radius={104} arc={0.3} color="#6f6f74" seconds={7} />
        <Ring radius={82} arc={0.42} color="#a6a6ab" seconds={5.5} reverse />
        <Ring radius={60} arc={0.24} color="#f2f2f3" seconds={4} />
      </div>
      <svg viewBox="0 0 560 160" preserveAspectRatio="none" fill="none" className="absolute inset-x-0 bottom-1 h-10 w-full">
        <path
          className="line-draw"
          pathLength={1}
          d="M-20 100C60 20 110 120 190 70S310-20 380 50 500 100 580 0"
          stroke="#3d3d41"
          strokeWidth="3"
          strokeLinecap="round"
        />
      </svg>
    </div>
  )
}

/** Each ring is its own picture, so the browser can turn it without redrawing the panel. */
function Ring({ radius, arc, color, seconds, reverse = false }: { radius: number; arc: number; color: string; seconds: number; reverse?: boolean }) {
  return (
    <svg
      viewBox="0 0 224 224"
      fill="none"
      strokeWidth="12"
      className="ring-turn absolute inset-0 h-full w-full"
      style={{ animationDuration: `${seconds}s`, animationDirection: reverse ? 'reverse' : 'normal' }}
    >
      <circle cx="112" cy="112" r={radius} stroke="#2b2b2e" />
      <circle cx="112" cy="112" r={radius} stroke={color} strokeLinecap="round" pathLength={1} strokeDasharray={`${arc} ${1 - arc}`} />
    </svg>
  )
}

function Feature({ icon, text }: { icon: ReactNode; text: string }) {
  return (
    <li className="flex animate-rise items-center gap-3">
      <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-white text-black" aria-hidden="true">
        {icon}
      </span>
      {text}
    </li>
  )
}
