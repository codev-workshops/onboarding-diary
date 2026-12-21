import {
  FEEDBACK_SORT_LABELS,
  FEEDBACK_TYPE_LABELS,
  type Feedback,
} from '@onboarding-diary/shared';
import { Pencil, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { optionsFrom } from '../../components/ui/options';
import { SelectField } from '../../components/ui/SelectField';
import { TextField } from '../../components/ui/TextField';
import { feedbackKeys, listFeedback } from '../../lib/feedback-api';
import { EntryListBody, EntryListLayout } from '../entries/EntryList';
import { useEntryList } from '../entries/entry-list';
import { formatDate } from '../tasks/task-format';
import { useEntryScope } from '../entries/entry-scope';
import { DeleteFeedbackDialog, FeedbackTypeBadge } from './feedback-ui';

const FILTER_KEYS = ['from', 'to', 'type'] as const;
const TYPE_OPTIONS = optionsFrom(FEEDBACK_TYPE_LABELS);
const SORT_OPTIONS = optionsFrom(FEEDBACK_SORT_LABELS);

function FilterFields({
  params,
  onChange,
}: {
  params: URLSearchParams;
  onChange: (key: string, value: string) => void;
}) {
  const value = (key: string) => params.get(key) ?? '';
  return (
    <>
      <TextField
        label="From"
        type="date"
        value={value('from')}
        max={value('to') || undefined}
        onChange={(e) => onChange('from', e.target.value)}
      />
      <TextField
        label="To"
        type="date"
        value={value('to')}
        min={value('from') || undefined}
        onChange={(e) => onChange('to', e.target.value)}
      />
      <SelectField
        label="Type"
        emptyOption="All types"
        options={TYPE_OPTIONS}
        value={value('type')}
        onChange={(e) => onChange('type', e.target.value)}
      />
      <SelectField
        label="Sort by"
        options={SORT_OPTIONS}
        value={value('sort') || 'date:desc'}
        onChange={(e) => onChange('sort', e.target.value === 'date:desc' ? '' : e.target.value)}
      />
    </>
  );
}

function RowActions({
  feedback,
  listState,
  onDelete,
}: {
  feedback: Feedback;
  listState: { listSearch: string };
  onDelete: () => void;
}) {
  return (
    <div className="flex items-center gap-1">
      <Link
        to={`/feedback/${feedback.id}/edit`}
        state={listState}
        aria-label={`Edit ${feedback.subject}`}
        className={buttonClasses('ghost', 'px-3')}
      >
        <Pencil aria-hidden="true" className="size-4" />
      </Link>
      <Button
        variant="ghost"
        className="px-3"
        aria-label={`Delete ${feedback.subject}`}
        onClick={onDelete}
      >
        <Trash2 aria-hidden="true" className="size-4 text-red-600" />
      </Button>
    </div>
  );
}

export function FeedbackListPage() {
  const [deleting, setDeleting] = useState<Feedback | null>(null);
  const scope = useEntryScope();
  const list = useEntryList({
    filterKeys: FILTER_KEYS,
    queryKey: feedbackKeys.list,
    fetch: listFeedback,
  });
  const { params, setFilter, detailState } = list;

  return (
    <>
      <EntryListLayout
        title="Feedback"
        description="What's working, what could be better, and anything that worries you."
        newLabel="New feedback"
        newPath="/feedback/new"
        list={list}
        filters={<FilterFields params={params} onChange={setFilter} />}
      >
        <EntryListBody
          list={list}
          result={list.result}
          noun="feedback"
          emptyMessage="No feedback yet. Share how onboarding is going!"
          newLabel="New feedback"
          newPath="/feedback/new"
        >
          {(data) => (
            <>
              <div className="hidden overflow-x-auto rounded-xl bg-white shadow-sm ring-1 ring-slate-200 md:block">
                <table className="w-full text-left text-sm">
                  <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-600">
                    <tr>
                      <th scope="col" className="px-4 py-3 font-medium">
                        Date
                      </th>
                      <th scope="col" className="px-4 py-3 font-medium">
                        Subject
                      </th>
                      <th scope="col" className="px-4 py-3 font-medium">
                        Type
                      </th>
                      {!scope.readOnly && (
                        <th scope="col" className="px-4 py-3 font-medium">
                          <span className="sr-only">Actions</span>
                        </th>
                      )}
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {data.data.map((feedback) => (
                      <tr key={feedback.id}>
                        <td className="whitespace-nowrap px-4 py-2 text-slate-600">
                          {formatDate(feedback.date)}
                        </td>
                        <td className="px-4 py-2">
                          <Link
                            to={scope.path(`/feedback/${feedback.id}`)}
                            state={detailState}
                            className="font-medium text-slate-900 hover:underline"
                          >
                            {feedback.subject}
                          </Link>
                          <p className="line-clamp-1 text-slate-500">{feedback.details}</p>
                        </td>
                        <td className="px-4 py-2">
                          <FeedbackTypeBadge type={feedback.type} />
                        </td>
                        {!scope.readOnly && (
                          <td className="px-4 py-2">
                            <RowActions
                              feedback={feedback}
                              listState={detailState}
                              onDelete={() => setDeleting(feedback)}
                            />
                          </td>
                        )}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <ul className="flex flex-col gap-3 md:hidden">
                {data.data.map((feedback) => (
                  <li
                    key={feedback.id}
                    className="rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <Link
                          to={scope.path(`/feedback/${feedback.id}`)}
                          state={detailState}
                          className="font-medium break-words text-slate-900 hover:underline"
                        >
                          {feedback.subject}
                        </Link>
                        <p className="mt-0.5 text-sm text-slate-600">{formatDate(feedback.date)}</p>
                      </div>
                      <FeedbackTypeBadge type={feedback.type} />
                    </div>
                    <p className="mt-2 line-clamp-2 text-sm text-slate-600">{feedback.details}</p>
                    {!scope.readOnly && (
                      <div className="mt-2 flex justify-end">
                        <RowActions
                          feedback={feedback}
                          listState={detailState}
                          onDelete={() => setDeleting(feedback)}
                        />
                      </div>
                    )}
                  </li>
                ))}
              </ul>
            </>
          )}
        </EntryListBody>
      </EntryListLayout>
      {deleting && <DeleteFeedbackDialog feedback={deleting} onClose={() => setDeleting(null)} />}
    </>
  );
}
