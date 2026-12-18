import type { ProjectInput, ProjectStatus } from '../../api/types'

export interface ProjectFormValues {
  name: string
  description: string
  status: ProjectStatus
  startDate: string
  endDate: string
}

export type ProjectFormErrors = Partial<Record<keyof ProjectFormValues, string>>

/** Mirrors the backend rules; the server remains authoritative. */
export function validateProject(values: ProjectFormValues): ProjectFormErrors {
  const errors: ProjectFormErrors = {}
  const name = values.name.trim()
  if (!name) errors.name = 'Project name is required.'
  else if (name.length > 120) errors.name = 'Project name must be at most 120 characters.'
  if (values.description.trim().length > 2000) errors.description = 'Description must be at most 2000 characters.'
  // ISO dates (YYYY-MM-DD) compare correctly as strings.
  if (values.startDate && values.endDate && values.endDate < values.startDate) {
    errors.endDate = 'The end date cannot be before the start date.'
  }
  return errors
}

export function toProjectInput(values: ProjectFormValues): ProjectInput {
  return {
    name: values.name.trim(),
    description: values.description.trim() || null,
    status: values.status,
    startDate: values.startDate || null,
    endDate: values.endDate || null,
  }
}
