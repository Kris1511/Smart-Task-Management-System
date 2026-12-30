import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { deleteAttachment, listAttachments, uploadAttachment, type FileOwner, type UploadOptions } from '../../api/attachments'

/** Below the key of the tasks or projects, so a live change of the project reloads the files too. */
const ownerKey = (owner: FileOwner) => [owner.kind]

export function useAttachments(owner: FileOwner) {
  return useQuery({ queryKey: [...ownerKey(owner), 'files', owner.id], queryFn: () => listAttachments(owner) })
}

function useFileMutation<TArgs, TResult>(owner: FileOwner, fn: (args: TArgs) => Promise<TResult>) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: fn,
    // A task's history changes as well.
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ownerKey(owner) }),
  })
}

export const useUploadAttachment = (owner: FileOwner) =>
  useFileMutation(owner, ({ file, ...options }: { file: File } & UploadOptions) => uploadAttachment(owner, file, options))
export const useDeleteAttachment = (owner: FileOwner) => useFileMutation(owner, (id: number) => deleteAttachment(owner, id))
