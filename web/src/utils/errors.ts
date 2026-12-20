import { ApiError } from '../api/client'

export function errorText(e: unknown) {
  if (e instanceof ApiError) return e.message
  if (e instanceof Error) return e.message
  return 'Что-то пошло не так'
}
