import {
  type DashboardSummary,
  ENTRY_TYPE_LABELS,
  type EntryType,
  IssueSeverity,
  type RecentEntry,
} from '@onboarding-diary/shared';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import {
  ListChecks,
  type LucideIcon,
  MessageSquare,
  NotebookPen,
  TriangleAlert,
} from 'lucide-react';
import { Link, useSearchParams } from 'react-router-dom';
import { useCurrentUser } from '../../auth/auth-context';
import { Card } from '../../components/ui/Card';
import { SelectField } from '../../components/ui/SelectField';
import { Spinner } from '../../components/ui/Spinner';
import { TextField } from '../../components/ui/TextField';
import { dashboardKeys, getDashboard } from '../../lib/dashboard-api';
import { localTodayIso } from '../../lib/dates';
import { listAllRecruits, recruitKeys } from '../../lib/users-api';
import { PageHeader } from '../../pages/PageHeader';
import { SeverityBadge } from '../issues/issue-ui';
import { TaskProgress } from '../recruits/recruit-ui';
import { errorMessage, formatDate } from '../tasks/task-format';
import { parsePreset, presetRange, RANGE_LABELS, RANGE_PRESETS } from './date-range';

const TYPES: Record<EntryType, { path: string; plural: string; icon: LucideIcon }> = {
  task: { path: 'tasks', plural: 'Tasks', icon: ListChecks },
  issue: { path: 'issues', plural: 'Issues', icon: TriangleAlert },
  feedback: { path: 'feedback', plural: 'Feedback', icon: MessageSquare },
  note: { path: 'notes', plural: 'Notes', icon: NotebookPen },
};

const COUNT_KEYS = {
  task: 'tasks',
  issue: 'issues',
  feedback: 'feedback',
  note: 'notes',
} as const satisfies Record<EntryType, keyof DashboardSummary['counts']>;

const PRESET_OPTIONS = RANGE_PRESETS.map((value) => ({ value, label: RANGE_LABELS[value] }));
const FROM_AFTER_TO = 'Must be on or after the start date';

/** Spec §4.2 R5, §4.3 M3, §7.6: the range, recruit (managers/admins) and owner live in the URL. */
export function DashboardPage() {
  const user = useCurrentUser();
  const isRecruit = user.role === 'RECRUIT';
  const [params, setParams] = useSearchParams();
  const today = localTodayIso();
  const preset = parsePreset(params.get('range'));
  const range =
    preset === 'custom'
      ? { from: params.get('from') ?? undefined, to: params.get('to') ?? undefined }
      : presetRange(preset, today);
  const ownerId = isRecruit ? undefined : (params.get('ownerId') ?? undefined);
  const rangeError = range.from && range.to && range.from > range.to ? FROM_AFTER_TO : undefined;

  const query = new URLSearchParams();
  for (const [key, value] of Object.entries({ ownerId, ...range })) {
    if (value) query.set(key, value);
  }
  const queryString = query.toString();
  const summary = useQuery({
    queryKey: dashboardKeys.summary(user.role, queryString),
    queryFn: () => getDashboard(queryString),
    enabled: !rangeError,
    placeholderData: keepPreviousData,
  });

  const update = (changes: Record<string, string>) =>
    setParams(
      (prev) => {
        const next = new URLSearchParams(prev);
        for (const [key, value] of Object.entries(changes)) {
          if (value) next.set(key, value);
          else next.delete(key);
        }
        return next;
      },
      { replace: true },
    );

  return (
    <>
      <PageHeader
        title={`Welcome, ${user.name.split(' ')[0]}`}
        description={
          isRecruit ? 'Your onboarding at a glance.' : 'Onboarding progress at a glance.'
        }
      />
      <section
        aria-label="Dashboard filters"
        className="mb-6 grid gap-4 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200 sm:grid-cols-2 lg:grid-cols-4"
      >
        {!isRecruit && (
          <RecruitSelect value={ownerId ?? ''} onChange={(id) => update({ ownerId: id })} />
        )}
        <SelectField
          label="Date range"
          options={PRESET_OPTIONS}
          value={preset}
          onChange={(e) => {
            const next = parsePreset(e.target.value);
            // Custom starts from the range currently shown, so switching doesn't lose it.
            const shown = next === 'custom' ? range : {};
            update({
              range: next === 'all' ? '' : next,
              from: shown.from ?? '',
              to: shown.to ?? '',
            });
          }}
        />
        {preset === 'custom' && (
          <>
            <TextField
              label="From"
              type="date"
              max={range.to ?? today}
              value={range.from ?? ''}
              onChange={(e) => update({ from: e.target.value })}
            />
            <TextField
              label="To"
              type="date"
              min={range.from}
              max={today}
              value={range.to ?? ''}
              error={rangeError}
              onChange={(e) => update({ to: e.target.value })}
            />
          </>
        )}
      </section>
      {rangeError ? null : summary.isPending ? (
        <div className="flex justify-center py-12">
          <Spinner />
        </div>
      ) : summary.isError ? (
        <Card title="Could not load the dashboard">
          <p className="text-sm text-slate-600">{errorMessage(summary.error)}</p>
        </Card>
      ) : (
        <Summary
          data={summary.data}
          linkPrefix={(owner) => (isRecruit ? '' : `/recruits/${owner}`)}
          showOwner={!isRecruit && !ownerId}
        />
      )}
    </>
  );
}

function RecruitSelect({ value, onChange }: { value: string; onChange: (id: string) => void }) {
  const user = useCurrentUser();
  const recruits = useQuery({ queryKey: recruitKeys.allList, queryFn: listAllRecruits });
  const options = (recruits.data ?? []).map((r) => ({
    value: r.id,
    label: r.isActive ? r.name : `${r.name} (inactive)`,
  }));
  // A saved recruit who has left scope (e.g. reassigned) stays selected, so "All" can clear it.
  if (value && recruits.isSuccess && !options.some((o) => o.value === value)) {
    options.push({ value, label: 'Recruit not found' });
  }
  return (
    <SelectField
      label="Recruit"
      emptyOption={user.role === 'ADMIN' ? 'All recruits' : 'All my recruits'}
      options={options}
      value={value}
      disabled={recruits.isPending}
      onChange={(e) => onChange(e.target.value)}
    />
  );
}

function Summary({
  data,
  linkPrefix,
  showOwner,
}: {
  data: DashboardSummary;
  linkPrefix: (ownerId: string) => string;
  showOwner: boolean;
}) {
  const { counts, taskCompletion, openIssues, recent } = data;
  return (
    <div className="flex flex-col gap-6">
      <dl className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        {(Object.keys(TYPES) as EntryType[]).map((type) => {
          const { plural, icon: Icon } = TYPES[type];
          return (
            <div key={type} className="rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200">
              <dt className="flex items-center gap-2 text-sm font-medium text-slate-600">
                <Icon aria-hidden="true" className="size-4 text-indigo-600" />
                {plural}
              </dt>
              <dd className="mt-2 text-2xl font-semibold text-slate-900">
                {counts[COUNT_KEYS[type]]}
              </dd>
            </div>
          );
        })}
      </dl>
      <div className="grid gap-6 lg:grid-cols-2">
        <Card title="Task completion">
          {taskCompletion.total === 0 ? (
            <p className="text-sm text-slate-600">No tasks in this range.</p>
          ) : (
            <TaskProgress completion={taskCompletion} />
          )}
        </Card>
        <Card title="Open issues" description={`${openIssues.total} not resolved`}>
          {openIssues.total === 0 ? (
            <p className="text-sm text-slate-600">No open issues.</p>
          ) : (
            <ul className="flex flex-wrap gap-3">
              {IssueSeverity.options.map((severity) => (
                <li key={severity} className="flex items-center gap-2 text-sm text-slate-800">
                  <SeverityBadge severity={severity} />
                  <span>{openIssues.bySeverity[severity]}</span>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>
      <Card title="Recent entries">
        {recent.length === 0 ? (
          <p className="text-sm text-slate-600">No entries in this range.</p>
        ) : (
          <ul className="divide-y divide-slate-100">
            {recent.map((entry) => (
              <RecentItem
                key={`${entry.type}-${entry.id}`}
                entry={entry}
                href={`${linkPrefix(entry.owner.id)}/${TYPES[entry.type].path}/${entry.id}`}
                showOwner={showOwner}
              />
            ))}
          </ul>
        )}
      </Card>
    </div>
  );
}

function RecentItem({
  entry,
  href,
  showOwner,
}: {
  entry: RecentEntry;
  href: string;
  showOwner: boolean;
}) {
  const Icon = TYPES[entry.type].icon;
  return (
    <li className="flex items-start gap-3 py-3 first:pt-0 last:pb-0">
      <Icon aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-slate-500" />
      <div className="min-w-0 flex-1">
        <Link to={href} className="link text-sm font-medium break-words">
          <span className="sr-only">{ENTRY_TYPE_LABELS[entry.type]}: </span>
          {entry.title}
        </Link>
        <p className="text-xs text-slate-500">
          {ENTRY_TYPE_LABELS[entry.type]} · {formatDate(entry.date)}
          {showOwner && ` · ${entry.owner.name}`}
        </p>
      </div>
    </li>
  );
}
