import { useState, type FormEvent } from 'react'
import { ApiError } from '../../api/client'
import type { Project, ProjectRole, TeamMember } from '../../api/types'
import { Button } from '../../components/ui/Button'
import { Dialog } from '../../components/ui/Dialog'
import { SelectField } from '../../components/ui/FormField'
import { useAddMember } from '../projects/queries'

/**
 * Adds a team member to another project the caller manages. `projects` are the projects offered
 * (the server checks again that the caller may manage the chosen one). Mount only while open.
 */
export function AddToProjectDialog({ member, projects, onClose, onAdded }: { member: TeamMember; projects: Project[]; onClose: () => void; onAdded: (project: Project) => void }) {
  const add = useAddMember()
  const [projectId, setProjectId] = useState('')
  const [role, setRole] = useState<ProjectRole>('MEMBER')
  const [fieldError, setFieldError] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  // Employees can be project members only (enforced by the server too).
  const canBeManager = member.role !== 'EMPLOYEE'

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    const project = projects.find((p) => String(p.id) === projectId)
    if (!project) {
      setFieldError('Choose a project.')
      return
    }
    try {
      await add.mutateAsync({ projectId: project.id, userId: member.userId, role })
      onAdded(project)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Something went wrong. Please try again.')
    }
  }

  return (
    <Dialog open onClose={onClose} title={`Add ${member.fullName} to a project`} description="Projects you manage that they are not part of yet.">
      <form noValidate onSubmit={submit} className="flex flex-col gap-4">
        {error && (
          <div role="alert" className="rounded-lg border border-critical/30 bg-critical/5 px-3 py-2 text-sm text-critical-ink">
            {error}
          </div>
        )}
        <SelectField
          label="Project"
          name="projectId"
          required
          value={projectId}
          error={fieldError ?? undefined}
          onChange={(e) => {
            setProjectId(e.target.value)
            setFieldError(null)
          }}
        >
          <option value="">Choose a project</option>
          {projects.map((p) => (
            <option key={p.id} value={p.id}>
              {p.name}
            </option>
          ))}
        </SelectField>
        <SelectField
          label="Project role"
          name="projectRole"
          value={role}
          onChange={(e) => setRole(e.target.value as ProjectRole)}
          hint={canBeManager ? 'Managers can edit the project and its members.' : 'Employees can be members only.'}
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
          <Button type="submit" loading={add.isPending}>
            Add to project
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
