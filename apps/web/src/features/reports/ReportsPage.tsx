import {
  FEEDBACK_TYPE_LABELS,
  ISSUE_SEVERITY_LABELS,
  ISSUE_STATUS_LABELS,
  IssueSeverity,
  REPORT_PREVIEW_ROWS,
  REPORT_TYPE_LABELS,
  type ReportPreview,
  ReportType,
  TASK_STATUS_LABELS,
} from '@onboarding-diary/shared';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Download, Eye } from 'lucide-react';
import { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { toast } from 'sonner';
import { useCurrentUser } from '../../auth/auth-context';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { SelectField } from '../../components/ui/SelectField';
import { Spinner } from '../../components/ui/Spinner';
import { TextField } from '../../components/ui/TextField';
import { localTodayIso } from '../../lib/dates';
import { downloadReport, previewReport, reportKeys } from '../../lib/reports-api';
import { getRecruit, recruitKeys } from '../../lib/users-api';
import { PageHeader } from '../../pages/PageHeader';
import { parsePreset, RANGE_LABELS, RANGE_PRESETS } from '../dashboard/date-range';
import { RecruitSelect } from '../recruits/RecruitSelect';
import { errorMessage, formatDate } from '../tasks/task-format';
import { rangeError, reportRange } from './report-range';

const PRESET_OPTIONS = RANGE_PRESETS.map((value) => ({ value, label: RANGE_LABELS[value] }));
const TYPE_OPTIONS = ReportType.options.map((value) => ({
  value,
  label: REPORT_TYPE_LABELS[value],
}));

function parseType(value: string | null): ReportType {
  return ReportType.options.find((t) => t === value) ?? 'combined';
}

/** Spec §4.2 R6, §4.3 M4, §7 flow 8. The form lives in the URL (`?ownerId=` pre-selects). */
export function ReportsPage() {
  const user = useCurrentUser();
  const isRecruit = user.role === 'RECRUIT';
  const [params, setParams] = useSearchParams();
  const today = localTodayIso();

  const ownerId = isRecruit ? user.id : (params.get('ownerId') ?? '');
  // Fetched on its own: admins can also report on users promoted out of the recruit list.
  const owner = useQuery({
    queryKey: recruitKeys.detail(ownerId),
    queryFn: () => getRecruit(ownerId),
    enabled: !isRecruit && !!ownerId,
  });
  const startDate = isRecruit ? user.startDate : owner.data?.startDate;
  const preset = parsePreset(params.get('range'));
  const range =
    preset === 'custom'
      ? { from: params.get('from') ?? '', to: params.get('to') ?? '' }
      : startDate
        ? reportRange(preset, today, startDate)
        : { from: '', to: '' };
  const type = parseType(params.get('type'));
  const includeNotes = type === 'combined' && params.get('includeNotes') === 'true';
  const dateError = rangeError(range.from, range.to);

  const ready = !!ownerId && !!range.from && !!range.to && !dateError;
  const query = new URLSearchParams({
    ...(!isRecruit && { ownerId }),
    from: range.from,
    to: range.to,
    type,
    ...(includeNotes && { includeNotes: 'true' }),
  }).toString();

  const [previewed, setPreviewed] = useState<string | null>(null);
  const preview = useQuery({
    queryKey: reportKeys.preview(previewed ?? ''),
    queryFn: () => previewReport(previewed!),
    enabled: previewed !== null,
  });
  const download = useMutation({
    mutationFn: (format: 'pdf' | 'csv') => downloadReport(query, format),
    onError: (error) => toast.error(errorMessage(error)),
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
        title="Reports"
        description={
          isRecruit
            ? 'Preview and download a report of your onboarding.'
            : 'Preview and download a report for one recruit.'
        }
      />
      <Card>
        <form
          className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3"
          onSubmit={(e) => {
            e.preventDefault();
            if (ready) setPreviewed(query);
          }}
        >
          {!isRecruit && (
            <RecruitSelect
              value={ownerId}
              selectedName={owner.data?.name}
              emptyOption="Choose a recruit"
              onChange={(id) => update({ ownerId: id })}
            />
          )}
          <SelectField
            label="Date range"
            options={PRESET_OPTIONS}
            value={preset}
            onChange={(e) => {
              const next = parsePreset(e.target.value);
              // Custom starts from the range currently shown, so switching doesn't lose it.
              const shown = next === 'custom' ? range : { from: '', to: '' };
              update({ range: next === 'all' ? '' : next, from: shown.from, to: shown.to });
            }}
          />
          {preset === 'custom' && (
            <>
              <TextField
                label="From"
                type="date"
                max={range.to || today}
                value={range.from}
                onChange={(e) => update({ from: e.target.value })}
              />
              <TextField
                label="To"
                type="date"
                min={range.from}
                max={today}
                value={range.to}
                error={dateError}
                onChange={(e) => update({ to: e.target.value })}
              />
            </>
          )}
          <SelectField
            label="Report type"
            options={TYPE_OPTIONS}
            value={type}
            onChange={(e) => update({ type: e.target.value })}
          />
          {type === 'combined' && (
            <label className="flex min-h-11 items-center gap-2 self-end text-sm text-slate-800">
              <input
                type="checkbox"
                className="size-4 rounded border-slate-300 text-indigo-600"
                checked={includeNotes}
                onChange={(e) => update({ includeNotes: e.target.checked ? 'true' : '' })}
              />
              Include notes
            </label>
          )}
          <div className="flex flex-wrap gap-2 sm:col-span-2 lg:col-span-3">
            <Button type="submit" disabled={!ready}>
              <Eye aria-hidden="true" className="size-4" />
              Preview
            </Button>
            {(['pdf', 'csv'] as const).map((format) => (
              <Button
                key={format}
                variant="secondary"
                disabled={!ready || (download.isPending && download.variables !== format)}
                isLoading={download.isPending && download.variables === format}
                onClick={() => download.mutate(format)}
              >
                {!(download.isPending && download.variables === format) && (
                  <Download aria-hidden="true" className="size-4" />
                )}
                Download {format.toUpperCase()}
              </Button>
            ))}
          </div>
          {range.from && range.to && !dateError && (
            <p className="text-sm text-slate-600 sm:col-span-2 lg:col-span-3">
              {formatDate(range.from)} to {formatDate(range.to)}
            </p>
          )}
        </form>
      </Card>
      {previewed !== null && previewed === query && (
        <section aria-label="Report preview" className="mt-6">
          {preview.isPending ? (
            <div className="flex justify-center py-12">
              <Spinner />
            </div>
          ) : preview.isError ? (
            <Card title="Could not load the preview">
              <p className="text-sm text-slate-600">{errorMessage(preview.error)}</p>
            </Card>
          ) : (
            <Preview report={preview.data} />
          )}
        </section>
      )}
    </>
  );
}

function Preview({ report }: { report: ReportPreview }) {
  const { owner, summary, sections } = report;
  const { counts, taskCompletion, openIssues } = summary;
  return (
    <div className="flex flex-col gap-6">
      <Card title={`${owner.name} · ${owner.department}`} description="Summary">
        <dl className="grid gap-3 text-sm sm:grid-cols-3">
          <div>
            <dt className="text-slate-600">Entries</dt>
            <dd className="font-medium text-slate-900">
              {counts.tasks} tasks, {counts.issues} issues, {counts.feedback} feedback,{' '}
              {counts.notes} notes
            </dd>
          </div>
          <div>
            <dt className="text-slate-600">Task completion</dt>
            <dd className="font-medium text-slate-900">
              {taskCompletion.done}/{taskCompletion.total} done ({taskCompletion.pct}%)
            </dd>
          </div>
          <div>
            <dt className="text-slate-600">Open issues</dt>
            <dd className="font-medium text-slate-900">
              {openIssues.total} (
              {IssueSeverity.options
                .map((s) => `${ISSUE_SEVERITY_LABELS[s]} ${openIssues.bySeverity[s]}`)
                .join(', ')}
              )
            </dd>
          </div>
        </dl>
      </Card>
      {sections.tasks && (
        <PreviewSection
          title="Tasks"
          total={sections.tasks.total}
          rows={sections.tasks.rows.map((t) => [
            t.id,
            t.date,
            t.title,
            TASK_STATUS_LABELS[t.status],
          ])}
        />
      )}
      {sections.issues && (
        <PreviewSection
          title="Issues"
          total={sections.issues.total}
          rows={sections.issues.rows.map((i) => [
            i.id,
            i.date,
            i.title,
            `${ISSUE_SEVERITY_LABELS[i.severity]} · ${ISSUE_STATUS_LABELS[i.status]}`,
          ])}
        />
      )}
      {sections.feedback && (
        <PreviewSection
          title="Feedback"
          total={sections.feedback.total}
          rows={sections.feedback.rows.map((f) => [
            f.id,
            f.date,
            f.subject,
            FEEDBACK_TYPE_LABELS[f.type],
          ])}
        />
      )}
      {sections.notes && (
        <PreviewSection
          title="Additional notes"
          total={sections.notes.total}
          rows={sections.notes.rows.map((n) => [n.id, n.date, n.title, n.tags.join(', ')])}
        />
      )}
    </div>
  );
}

function PreviewSection({
  title,
  total,
  rows,
}: {
  title: string;
  total: number;
  rows: [id: string, date: string, title: string, detail: string][];
}) {
  return (
    <Card
      title={`${title} (${total})`}
      description={
        total > REPORT_PREVIEW_ROWS ? `First ${REPORT_PREVIEW_ROWS} of ${total}` : undefined
      }
    >
      {rows.length === 0 ? (
        <p className="text-sm text-slate-600">No entries in this range.</p>
      ) : (
        <ul className="divide-y divide-slate-100">
          {rows.map(([id, date, rowTitle, detail]) => (
            <li key={id} className="flex flex-wrap items-baseline gap-x-3 py-2 text-sm">
              <span className="w-24 shrink-0 text-slate-500">{formatDate(date)}</span>
              <span className="min-w-0 flex-1 font-medium break-words text-slate-900">
                {rowTitle}
              </span>
              {detail && <span className="text-slate-600">{detail}</span>}
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
