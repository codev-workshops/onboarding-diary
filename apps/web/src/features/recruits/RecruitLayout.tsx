import { ROLE_LABELS } from '@onboarding-diary/shared';
import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, FileText } from 'lucide-react';
import { useMemo } from 'react';
import { Link, NavLink, Outlet, useParams } from 'react-router-dom';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { FullPageSpinner } from '../../components/ui/Spinner';
import { ApiError } from '../../lib/api';
import { cn } from '../../lib/cn';
import { getRecruit, recruitKeys } from '../../lib/users-api';
import { type EntryScope, EntryScopeContext } from '../entries/entry-scope';
import { errorMessage, formatDate } from '../tasks/task-format';
import { formatDaysSinceStart, formatLastActivity } from './recruit-format';
import { InactiveBadge, TaskProgress } from './recruit-ui';
import { DocumentTitle } from '../../components/DocumentTitle';

const TABS = [
  ['tasks', 'Tasks'],
  ['issues', 'Issues'],
  ['feedback', 'Feedback'],
  ['notes', 'Notes'],
] as const;

function Stat({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <dt className="text-xs font-medium text-slate-500 uppercase">{label}</dt>
      <dd className="mt-1 text-sm text-slate-800">{children}</dd>
    </div>
  );
}

/** Spec §7.6: a recruit's summary and read-only entry tabs, for their manager or an admin. */
export function RecruitLayout() {
  const { recruitId = '' } = useParams();
  const query = useQuery({
    queryKey: recruitKeys.detail(recruitId),
    queryFn: () => getRecruit(recruitId),
  });
  const scope = useMemo<EntryScope>(
    () => ({ ownerId: recruitId, basePath: `/recruits/${recruitId}`, readOnly: true }),
    [recruitId],
  );

  if (query.isPending) return <FullPageSpinner />;
  if (query.isError) {
    const missing = query.error instanceof ApiError && query.error.code === 'NOT_FOUND';
    return (
      <Card title={missing ? 'Recruit not found' : 'Could not load this recruit'}>
        <p className="text-sm text-slate-600">
          {missing ? 'They may not be assigned to you.' : errorMessage(query.error)}
        </p>
        <Link to="/recruits" className="link mt-4 inline-block text-sm">
          Back to recruits
        </Link>
      </Card>
    );
  }
  const recruit = query.data;

  return (
    <>
      <Link to="/recruits" className="link mb-4 inline-flex items-center gap-1 text-sm">
        <ArrowLeft aria-hidden="true" className="size-4" />
        All recruits
      </Link>
      <header className="mb-4 flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <DocumentTitle title={recruit.name} />
            <h1 className="text-2xl font-semibold break-words text-slate-900">{recruit.name}</h1>
            <InactiveBadge isActive={recruit.isActive} />
          </div>
          <p className="mt-1 text-sm text-slate-600">
            {recruit.role !== 'RECRUIT' && `${ROLE_LABELS[recruit.role]} · `}
            {recruit.department} · {recruit.email}
          </p>
        </div>
        <Link to={`/reports?ownerId=${recruit.id}`} className={buttonClasses('secondary')}>
          <FileText aria-hidden="true" className="size-4" />
          Generate report
        </Link>
      </header>
      <dl className="mb-6 grid grid-cols-2 gap-4 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200 sm:grid-cols-3 lg:grid-cols-5">
        <Stat label="Start date">{formatDate(recruit.startDate)}</Stat>
        <Stat label="Days in">{formatDaysSinceStart(recruit.daysSinceStart)}</Stat>
        <Stat label="Tasks">
          <TaskProgress completion={recruit.taskCompletion} />
        </Stat>
        <Stat label="Open issues">{recruit.openIssues}</Stat>
        <Stat label="Last activity">{formatLastActivity(recruit.lastActivityAt)}</Stat>
      </dl>
      <nav
        aria-label="Entry types"
        className="mb-6 flex gap-1 overflow-x-auto border-b border-slate-200"
      >
        {TABS.map(([path, label]) => (
          <NavLink
            key={path}
            to={path}
            className={({ isActive }) =>
              cn(
                '-mb-px inline-flex min-h-11 items-center border-b-2 px-4 text-sm font-medium',
                isActive
                  ? 'border-indigo-600 text-indigo-700'
                  : 'border-transparent text-slate-600 hover:text-slate-900',
              )
            }
          >
            {label}
          </NavLink>
        ))}
      </nav>
      <EntryScopeContext.Provider value={scope}>
        <Outlet />
      </EntryScopeContext.Provider>
    </>
  );
}
