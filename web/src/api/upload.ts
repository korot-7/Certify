import { api, ApiError } from './client'

const TYPES = ['image/jpeg', 'image/png', 'application/pdf']

export async function uploadFile(purpose: 'certificate' | 'dispute', file: File): Promise<string> {
  if (!TYPES.includes(file.type)) throw new ApiError(422, 'bad_type', 'Подойдут JPEG, PNG или PDF')
  if (file.size > 10 * 1024 * 1024) throw new ApiError(422, 'too_large', 'Файл больше 10 МБ')
  const ticket = await api<{ upload_url: string; file_key: string }>('/uploads', {
    method: 'POST',
    body: { purpose, content_type: file.type, size: file.size },
  })
  const response = await fetch(ticket.upload_url, { method: 'PUT', headers: { 'Content-Type': file.type }, body: file, credentials: 'include' })
  if (!response.ok) throw new ApiError(response.status, 'upload_failed', 'Не удалось загрузить файл')
  return ticket.file_key
}
