export interface KnowledgeUploadEntry {
  id: number
  file: File
  status: 'waiting' | 'invalid' | 'uploading' | 'uploaded' | 'failed'
  error?: string
}

export function prepareKnowledgeFiles(files: File[]): KnowledgeUploadEntry[] {
  if (files.length > 20) throw new Error('Chọn tối đa 20 tệp mỗi lần tải lên.')
  return files.map((file, id) => {
    const error = !/\.(pdf|docx|txt|md)$/i.test(file.name)
      ? 'Chỉ hỗ trợ PDF, DOCX, TXT và Markdown (.md).'
      : !file.size || file.size > 10 * 1024 * 1024 ? 'Tệp phải có nội dung và không quá 10 MB.' : undefined
    return { id, file, status: error ? 'invalid' : 'waiting', error }
  })
}

export async function uploadKnowledgeFiles(
  entries: KnowledgeUploadEntry[],
  upload: (file: File) => Promise<unknown>,
  current: () => boolean,
  changed: (entries: KnowledgeUploadEntry[]) => void,
): Promise<KnowledgeUploadEntry[]> {
  let result = entries.map(entry => ({ ...entry }))
  const update = (id: number, status: KnowledgeUploadEntry['status'], error?: string) => {
    result = result.map(entry => entry.id === id ? { ...entry, status, error } : entry)
    if (current()) changed(result)
  }
  for (const entry of entries) {
    if (!current()) break
    if (!['waiting', 'failed'].includes(entry.status)) continue
    update(entry.id, 'uploading')
    try {
      await upload(entry.file)
      if (!current()) break
      update(entry.id, 'uploaded')
    } catch (failure) {
      if (!current()) break
      update(entry.id, 'failed', failure instanceof Error ? failure.message : 'Không tải lên được tệp này.')
      const status = (failure as { status?: number } | null)?.status
      if (status === 401 || status === 403) break
    }
  }
  return result
}
