import {
  FEEDBACK_TYPES, ISSUE_SEVERITIES, ISSUE_STATUSES, PRIORITIES, TASK_CATEGORIES, TASK_STATUSES,
  type FeedbackEntry, type IssueEntry, type NoteEntry, type TaskEntry,
} from '../api/types'
import { Badge } from '../components/Badge'
import { today, type Validator } from '../components/useForm'
import type { EntryConfig } from './EntryPage'

const addDays = (days: number) => {
  const d = new Date()
  d.setDate(d.getDate() + days)
  return d.toLocaleDateString('en-CA')
}

const notFuture: Validator = (v) => (v && v > today() ? 'Please choose today or an earlier date' : undefined)
const within30Days: Validator = (v) => (v && v > addDays(30) ? 'Please choose a date no more than 30 days ahead' : undefined)
const resolved = (values: Record<string, string>) => values.status === 'Resolved' || values.status === 'Closed'

export const tasksConfig: EntryConfig<TaskEntry> = {
  resource: 'tasks',
  title: 'Tasks',
  singular: 'Task',
  fields: [
    { name: 'date', label: 'Date', kind: 'date', required: true, validate: within30Days },
    { name: 'title', label: 'Title', kind: 'text', required: true, max: 150 },
    { name: 'description', label: 'Description', kind: 'textarea', max: 2000 },
    { name: 'category', label: 'Category', kind: 'select', options: TASK_CATEGORIES, required: true },
    { name: 'status', label: 'Status', kind: 'select', options: TASK_STATUSES, required: true },
    { name: 'priority', label: 'Priority', kind: 'select', options: PRIORITIES, required: true },
  ],
  filters: [
    { name: 'category', label: 'Category', options: TASK_CATEGORIES },
    { name: 'status', label: 'Status', options: TASK_STATUSES },
  ],
  columns: [
    { header: 'Date', render: (e) => e.date, className: 'whitespace-nowrap' },
    { header: 'Title', render: (e) => (<><span className="font-semibold">{e.title}</span>{e.description && <span className="block text-12 text-muted">{e.description}</span>}</>) },
    { header: 'Category', render: (e) => e.category },
    { header: 'Status', render: (e) => <Badge value={e.status} /> },
    { header: 'Priority', render: (e) => <Badge value={e.priority} /> },
  ],
  toValues: (e) => ({ date: e.date, title: e.title, description: e.description ?? '', category: e.category, status: e.status, priority: e.priority }),
  emptyValues: () => ({ date: today(), title: '', description: '', category: '', status: 'NotStarted', priority: 'Medium' }),
}

export const issuesConfig: EntryConfig<IssueEntry> = {
  resource: 'issues',
  title: 'Issues',
  singular: 'Issue',
  fields: [
    { name: 'date', label: 'Date', kind: 'date', required: true, validate: notFuture },
    { name: 'title', label: 'Title', kind: 'text', required: true, max: 150 },
    { name: 'description', label: 'Description', kind: 'textarea', required: true, max: 2000 },
    { name: 'severity', label: 'Severity', kind: 'select', options: ISSUE_SEVERITIES, required: true },
    { name: 'status', label: 'Status', kind: 'select', options: ISSUE_STATUSES, required: true },
    { name: 'resolutionNotes', label: 'Resolution notes', kind: 'textarea', required: true, max: 2000, visible: resolved, hint: 'How was this resolved?' },
  ],
  filters: [
    { name: 'status', label: 'Status', options: ISSUE_STATUSES },
    { name: 'severity', label: 'Severity', options: ISSUE_SEVERITIES },
  ],
  columns: [
    { header: 'Date', render: (e) => e.date, className: 'whitespace-nowrap' },
    { header: 'Title', render: (e) => (<><span className="font-semibold">{e.title}</span><span className="block text-12 text-muted">{e.description}</span></>) },
    { header: 'Severity', render: (e) => <Badge value={e.severity} /> },
    { header: 'Status', render: (e) => <Badge value={e.status} /> },
    { header: 'Resolution', render: (e) => <span className="text-12 text-muted">{e.resolutionNotes ?? '—'}</span> },
  ],
  toValues: (e) => ({ date: e.date, title: e.title, description: e.description, severity: e.severity, status: e.status, resolutionNotes: e.resolutionNotes ?? '' }),
  emptyValues: () => ({ date: today(), title: '', description: '', severity: 'Medium', status: 'Open', resolutionNotes: '' }),
}

export const feedbackConfig: EntryConfig<FeedbackEntry> = {
  resource: 'feedback',
  title: 'Feedback',
  singular: 'Feedback',
  fields: [
    { name: 'date', label: 'Date', kind: 'date', required: true, validate: notFuture },
    { name: 'subject', label: 'Subject', kind: 'text', required: true, max: 150 },
    { name: 'type', label: 'Type', kind: 'select', options: FEEDBACK_TYPES, required: true },
    { name: 'details', label: 'Details', kind: 'textarea', required: true, max: 4000 },
  ],
  filters: [{ name: 'type', label: 'Type', options: FEEDBACK_TYPES }],
  card: (e) => ({ title: e.subject, meta: <Badge value={e.type} />, body: e.details, footer: <p className="text-12 text-muted">{e.date}</p> }),
  toValues: (e) => ({ date: e.date, subject: e.subject, type: e.type, details: e.details }),
  emptyValues: () => ({ date: today(), subject: '', type: '', details: '' }),
}

const tagsValid: Validator = (v) => {
  const tags = v.split(',').map((t) => t.trim().toLowerCase()).filter(Boolean)
  if (new Set(tags).size > 10) return 'Please use at most 10 tags'
  return tags.every((t) => /^[a-z0-9-]{1,30}$/.test(t)) ? undefined : 'Tags may contain letters, digits and hyphens (max 30 characters each)'
}

export const notesConfig: EntryConfig<NoteEntry> = {
  resource: 'notes',
  title: 'Notes',
  singular: 'Note',
  fields: [
    { name: 'date', label: 'Date', kind: 'date', required: true, validate: notFuture },
    { name: 'title', label: 'Title', kind: 'text', required: true, max: 150 },
    { name: 'content', label: 'Content', kind: 'textarea', required: true, max: 10000 },
    { name: 'tags', label: 'Tags', kind: 'tags', hint: 'Comma-separated, e.g. git, week-1', validate: tagsValid },
  ],
  filters: [],
  tagFilter: true,
  card: (e) => ({
    title: e.title,
    meta: <span className="text-12 whitespace-nowrap text-muted">{e.date}</span>,
    body: e.content,
    footer: e.tags.length > 0 && (
      <ul className="flex flex-wrap gap-1" aria-label="Tags">
        {e.tags.map((t) => (<li key={t} className="rounded-full bg-page px-2 py-0.5 text-12 text-link">#{t}</li>))}
      </ul>
    ),
  }),
  toValues: (e) => ({ date: e.date, title: e.title, content: e.content, tags: e.tags.join(', ') }),
  emptyValues: () => ({ date: today(), title: '', content: '', tags: '' }),
}
