import type { RecruitSummary } from '@onboarding-diary/shared';
import { Badge } from '../../components/ui/Badge';

export function InactiveBadge({ isActive }: { isActive: boolean }) {
  return isActive ? null : <Badge tone="slate">Inactive</Badge>;
}

export function TaskProgress({ completion }: { completion: RecruitSummary['taskCompletion'] }) {
  const { done, total, pct } = completion;
  return (
    <div className="min-w-28">
      <p className="text-sm text-slate-700">
        {done}/{total} done <span className="text-slate-500">({pct}%)</span>
      </p>
      <div
        role="progressbar"
        aria-label="Tasks done"
        aria-valuenow={pct}
        aria-valuemin={0}
        aria-valuemax={100}
        className="mt-1 h-1.5 overflow-hidden rounded-full bg-slate-100"
      >
        <div className="h-full rounded-full bg-indigo-600" style={{ width: `${pct}%` }} />
      </div>
    </div>
  );
}
