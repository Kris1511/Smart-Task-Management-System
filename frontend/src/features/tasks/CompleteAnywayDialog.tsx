import { ConfirmDialog } from '../../components/ui/Dialog'

/** Asked when a manager completes a task that still waits for others. `message` is the server's reason. */
export function CompleteAnywayDialog({ message, loading, onConfirm, onCancel }: { message: string; loading: boolean; onConfirm: () => void; onCancel: () => void }) {
  return (
    <ConfirmDialog
      open
      title="Complete it anyway?"
      message={`${message} You manage this project, so you can complete it anyway. The task's history will say so.`}
      confirmLabel="Complete anyway"
      loading={loading}
      onConfirm={onConfirm}
      onCancel={onCancel}
    />
  )
}
