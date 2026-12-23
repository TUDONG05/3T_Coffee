const ALLOWED_TYPES = ['image/jpeg', 'image/png', 'image/webp']
export const AVATAR_MAX_INPUT_BYTES = 10 * 1024 * 1024
const AVATAR_SIZE = 512

/** True for avatars stored by this app (served with auth); false for external URLs such as the Google picture. */
export function isUploadedAvatar(url: string | null | undefined): url is string {
  return !!url && url.startsWith('/api/')
}

export function validateAvatarFile(file: Pick<File, 'type' | 'size'>): string {
  if (!ALLOWED_TYPES.includes(file.type)) return 'Chỉ hỗ trợ ảnh JPG, PNG hoặc WebP.'
  if (file.size > AVATAR_MAX_INPUT_BYTES) return 'Ảnh quá lớn. Vui lòng chọn ảnh nhỏ hơn 10 MB.'
  return ''
}

/** Center-crops to a square and downsizes, so uploads stay small and the server limit is never an issue. */
export async function prepareAvatar(file: File): Promise<Blob> {
  const failure = new Error('Không đọc được ảnh. Vui lòng chọn ảnh khác.')
  let bitmap: ImageBitmap
  try { bitmap = await createImageBitmap(file) } catch { throw failure }
  try {
    const side = Math.min(bitmap.width, bitmap.height)
    const size = Math.min(AVATAR_SIZE, side)
    const canvas = document.createElement('canvas')
    canvas.width = size
    canvas.height = size
    const context = canvas.getContext('2d')
    if (!context) throw failure
    context.drawImage(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side, 0, 0, size, size)
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.9))
    if (!blob) throw failure
    return blob
  } finally {
    bitmap.close()
  }
}
