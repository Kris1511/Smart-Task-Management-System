import { Check } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { ApiError } from '../../api/client'
import type { DirectoryUser, ProjectMember, ProjectRole } from '../../api/types'
import { Avatar } from '../../components/ui/Avatar'
import { Button } from '../../components/ui/Button'
import { Dialog } from '../../components/ui/Dialog'
import { SearchInput } from '../../components/ui/ListControls'
import { SelectField } from '../../components/ui/FormField'
import { Spinner } from '../../components/ui/Spinner'
import { useDebouncedValue } from '../../hooks/useDebouncedValue'
import { cn } from '../../utils/cn'
import { ROLE_LABELS } from '../../utils/format'
import { useAddMember, useDirectorySearch } from './queries'

/** Pick an active colleague from the directory and add them to the project. Mount only while open. */
export function AddMemberDialog({ projectId, members, onClose, onAdded }: { projectId: number; members: ProjectMember[]; onClose: () => void; onAdded: (member: ProjectMember) => void }) {
  const add = useAddMember()
  const [search, setSearch] = useState('')
  const q = useDebouncedValue(search.trim(), 300)
  const directory = useDirectorySearch(q, true)
  const [selected, setSelected] = useState<DirectoryUser | null>(null)
  const [role, setRole] = useState<ProjectRole>('MEMBER')
  const [error, setError] = useState<string | null>(null)

  const memberIds = new Set(members.map((m) => m.userId))
  const candidates = (directory.data ?? []).filter((u) => !memberIds.has(u.id))
  // Only accounts that may manage projects can be project managers (enforced by the server too).
  const canBeManager = selected !== null && selected.role !== 'EMPLOYEE'

  const choose = (user: DirectoryUser) => {
    setSelected(user)
    setError(null)
    if (user.role === 'EMPLOYEE') setRole('MEMBER')
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (!selected) {
      setError('Choose a person to add.')
      return
    }
    try {
      onAdded(await add.mutateAsync({ projectId, userId: selected.id, role }))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Something went wrong. Please try again.')
    }
  }

  return (
    <Dialog open onClose={onClose} title="Add member" description="Search active colleagues by name, email or job title.">
      <form noValidate onSubmit={submit} className="flex flex-col gap-4">
        {error && (
          <div role="alert" className="rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
            {error}
          </div>
        )}
        <SearchInput label="Search people" value={search} onChange={setSearch} placeholder="Search people" />

        <div className="max-h-64 overflow-y-auto rounded-lg border border-line" aria-busy={directory.isFetching || undefined}>
          {directory.isPending ? (
            <div className="flex justify-center py-6 text-brand-500">
              <Spinner />
            </div>
          ) : directory.isError ? (
            <p className="px-3 py-4 text-sm text-critical-ink">{directory.error.message}</p>
          ) : candidates.length === 0 ? (
            <p className="px-3 py-4 text-sm text-ink-muted">{q ? 'No one matches that search.' : 'Everyone listed is already a member.'}</p>
          ) : (
            <ul aria-label="People" className="divide-y divide-line">
              {candidates.map((user) => {
                const isSelected = selected?.id === user.id
                return (
                  <li key={user.id}>
                    <button
                      type="button"
                      aria-pressed={isSelected}
                      onClick={() => choose(user)}
                      className={cn('flex w-full items-center gap-3 px-3 py-2 text-left transition-colors hover:bg-page', isSelected && 'bg-brand-50')}
                    >
                      <Avatar name={user.fullName} size="sm" />
                      <span className="min-w-0 flex-1">
                        <span className="block truncate text-sm font-medium text-ink">{user.fullName}</span>
                        <span className="block truncate text-xs text-ink-muted">
                          {user.email}
                          {user.jobTitle && ` · ${user.jobTitle}`} · {ROLE_LABELS[user.role]}
                        </span>
                      </span>
                      {isSelected && <Check className="h-4 w-4 shrink-0 text-brand-500" aria-hidden="true" />}
                    </button>
                  </li>
                )
              })}
            </ul>
          )}
        </div>

        <SelectField
          label="Project role"
          name="projectRole"
          value={role}
          onChange={(e) => setRole(e.target.value as ProjectRole)}
          hint={selected && !canBeManager ? 'Employees can be members only.' : 'Managers can edit the project and its members.'}
        >
          <option value="MEMBER">Member</option>
          <option value="MANAGER" disabled={!canBeManager}>
            Manager
          </option>
        </SelectField>

        <div className="mt-2 flex justify-end gap-2">
          <Button variant="secondary" onClick={onClose} disabled={add.isPending}>
            Cancel
          </Button>
          <Button type="submit" loading={add.isPending} disabled={!selected}>
            {selected ? `Add ${selected.fullName}` : 'Add member'}
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
