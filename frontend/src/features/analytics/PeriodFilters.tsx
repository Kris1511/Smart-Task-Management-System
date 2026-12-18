import { FilterSelect } from '../../components/ui/ListControls'
import { useProjects } from '../projects/queries'
import { PERIOD_PRESETS, type PeriodPreset } from './period'
import type { PeriodFiltersState } from './usePeriodFilters'

const inputClass =
  'h-10 rounded-lg border border-line bg-surface px-3 text-sm font-normal text-ink focus:ring-2 focus:ring-brand-500/30 focus:outline-none aria-invalid:border-critical'

/** One filter row that scopes everything below it. */
export function PeriodFilters({ filters }: { filters: PeriodFiltersState }) {
  const { period, projectId, update } = filters
  const projects = useProjects({ page: 0, size: 100, sort: 'name,asc' })
  const options = projects.data?.content ?? []
  const unknownProject = projectId !== undefined && projects.isSuccess && !options.some((p) => p.id === projectId)

  const choosePreset = (value: string) => {
    const preset = value as PeriodPreset
    // Start a custom range from the dates on screen, so switching to it changes nothing yet.
    update(preset === 'custom' ? { period: 'custom', from: period.from, to: period.to } : { period: preset, from: null, to: null })
  }

  return (
    <div>
      <div role="group" aria-label="Filters" className="flex flex-wrap items-end gap-3">
        <FilterSelect label="Period" value={period.preset} onChange={choosePreset}>
          {PERIOD_PRESETS.map((p) => (
            <option key={p.value} value={p.value}>
              {p.label}
            </option>
          ))}
          <option value="custom">Custom range</option>
        </FilterSelect>
        {period.preset === 'custom' && (
          <>
            <label className="flex flex-col gap-1 text-xs font-medium text-ink-muted">
              From
              <input
                type="date"
                value={period.from}
                max={period.to || undefined}
                onChange={(e) => update({ from: e.target.value || null })}
                aria-invalid={period.error ? true : undefined}
                aria-describedby={period.error ? 'period-error' : undefined}
                className={inputClass}
              />
            </label>
            <label className="flex flex-col gap-1 text-xs font-medium text-ink-muted">
              To
              <input
                type="date"
                value={period.to}
                min={period.from || undefined}
                onChange={(e) => update({ to: e.target.value || null })}
                aria-invalid={period.error ? true : undefined}
                aria-describedby={period.error ? 'period-error' : undefined}
                className={inputClass}
              />
            </label>
          </>
        )}
        <FilterSelect label="Project" value={projectId ? String(projectId) : ''} onChange={(v) => update({ project: v || null })}>
          <option value="">All projects</option>
          {unknownProject && <option value={projectId}>Unavailable project</option>}
          {options.map((p) => (
            <option key={p.id} value={p.id}>
              {p.name}
            </option>
          ))}
        </FilterSelect>
      </div>
      {period.error && (
        <p id="period-error" role="alert" className="mt-2 text-sm text-critical-ink">
          {period.error}
        </p>
      )}
    </div>
  )
}
