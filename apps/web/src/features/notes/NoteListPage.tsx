import { NOTE_SEARCH_MAX, NOTE_SORT_LABELS, type Note } from '@onboarding-diary/shared';
import { Pencil, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { optionsFrom } from '../../components/ui/options';
import { SelectField } from '../../components/ui/SelectField';
import { TextField } from '../../components/ui/TextField';
import { listNotes, noteKeys } from '../../lib/notes-api';
import { DebouncedTextField } from '../entries/DebouncedTextField';
import { EntryListBody, EntryListLayout } from '../entries/EntryList';
import { useEntryList } from '../entries/entry-list';
import { formatDate } from '../tasks/task-format';
import { excerpt } from './note-format';
import { useEntryScope } from '../entries/entry-scope';
import { DeleteNoteDialog, TagChips } from './notes-ui';

const FILTER_KEYS = ['q', 'tag', 'from', 'to'] as const;
const SORT_OPTIONS = optionsFrom(NOTE_SORT_LABELS);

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
      <DebouncedTextField
        label="Search"
        placeholder="Title or content"
        maxLength={NOTE_SEARCH_MAX}
        value={value('q')}
        onCommit={(q) => onChange('q', q)}
      />
      <DebouncedTextField
        label="Tag"
        placeholder="e.g. team"
        maxLength={NOTE_SEARCH_MAX}
        value={value('tag')}
        normalize={(text) => text.toLowerCase()}
        onCommit={(tag) => onChange('tag', tag)}
      />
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
        label="Sort by"
        options={SORT_OPTIONS}
        value={value('sort') || 'date:desc'}
        onChange={(e) => onChange('sort', e.target.value === 'date:desc' ? '' : e.target.value)}
      />
    </>
  );
}

export function NoteListPage() {
  const [deleting, setDeleting] = useState<Note | null>(null);
  const scope = useEntryScope();
  const list = useEntryList({ filterKeys: FILTER_KEYS, queryKey: noteKeys.list, fetch: listNotes });
  const { params, setFilter, detailState } = list;

  return (
    <>
      <EntryListLayout
        title="Notes"
        description="Your onboarding journal: things you learned, links and reminders."
        newLabel="New note"
        newPath="/notes/new"
        list={list}
        filters={<FilterFields params={params} onChange={setFilter} />}
      >
        <EntryListBody
          list={list}
          result={list.result}
          noun="notes"
          emptyMessage="No notes yet. Write down something you learned!"
          newLabel="New note"
          newPath="/notes/new"
        >
          {(data) => (
            <ul className="flex flex-col gap-3">
              {data.data.map((note) => (
                <li
                  key={note.id}
                  className="rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200"
                >
                  <article aria-labelledby={`note-${note.id}`}>
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <Link
                          id={`note-${note.id}`}
                          to={scope.path(`/notes/${note.id}`)}
                          state={detailState}
                          className="font-medium break-words text-slate-900 hover:underline"
                        >
                          {note.title}
                        </Link>
                        <p className="mt-0.5 text-sm text-slate-600">{formatDate(note.date)}</p>
                      </div>
                      {!scope.readOnly && (
                        <div className="flex shrink-0 items-center gap-1">
                          <Link
                            to={`/notes/${note.id}/edit`}
                            state={detailState}
                            aria-label={`Edit ${note.title}`}
                            className={buttonClasses('ghost', 'px-3')}
                          >
                            <Pencil aria-hidden="true" className="size-4" />
                          </Link>
                          <Button
                            variant="ghost"
                            className="px-3"
                            aria-label={`Delete ${note.title}`}
                            onClick={() => setDeleting(note)}
                          >
                            <Trash2 aria-hidden="true" className="size-4 text-red-600" />
                          </Button>
                        </div>
                      )}
                    </div>
                    <p className="mt-2 line-clamp-2 text-sm break-words text-slate-600">
                      {excerpt(note.content)}
                    </p>
                    <TagChips
                      tags={note.tags}
                      onSelect={(tag) => setFilter('tag', tag)}
                      className="mt-3"
                    />
                  </article>
                </li>
              ))}
            </ul>
          )}
        </EntryListBody>
      </EntryListLayout>
      {deleting && <DeleteNoteDialog note={deleting} onClose={() => setDeleting(null)} />}
    </>
  );
}
