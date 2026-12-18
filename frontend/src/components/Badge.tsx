import { label } from '../api/types'

type Tone = 'brand' | 'soft' | 'neutral' | 'alert'

const tones: Record<Tone, string> = {
  brand: 'bg-brand text-on-brand border-brand',
  soft: 'bg-page text-link border-brand-light',
  neutral: 'bg-card text-muted border-line',
  alert: 'bg-alert text-on-brand border-alert',
}

const toneFor: Record<string, Tone> = {
  Completed: 'brand', Resolved: 'brand', Closed: 'neutral', Positive: 'brand',
  InProgress: 'soft', Open: 'soft', Suggestion: 'soft', Medium: 'soft',
  NotStarted: 'neutral', Low: 'neutral',
  Blocked: 'alert', High: 'alert', Critical: 'alert', Concern: 'alert', Overdue: 'alert',
  P1: 'alert', P2: 'brand', P3: 'soft', P4: 'neutral',
}

/** Status/severity pill. Colour is paired with the text label, never the only signal. */
export function Badge({ value, tone }: { value: string; tone?: Tone }) {
  return (
    <span className={`inline-block whitespace-nowrap rounded-full border px-2 py-0.5 text-12 font-semibold ${tones[tone ?? toneFor[value] ?? 'neutral']}`}>
      {label(value)}
    </span>
  )
}
