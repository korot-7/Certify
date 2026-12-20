import { Badge } from './ui'
import type { Tone } from '../utils/format'

export default function StatusTag({ map, value }: { map: Record<string, { label: string; tone: Tone }>; value: string | null | undefined }) {
  if (!value) return null
  const item = map[value] ?? { label: value, tone: 'neutral' as Tone }
  return <Badge tone={item.tone}>{item.label}</Badge>
}
