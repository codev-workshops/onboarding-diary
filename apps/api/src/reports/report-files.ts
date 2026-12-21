import type { Feedback, Issue, Note, ReportSection, Task } from '@onboarding-diary/shared';
import archiver from 'archiver';
import { stringify } from 'csv-stringify/sync';

export interface SectionRows {
  tasks: Task[];
  issues: Issue[];
  feedback: Feedback[];
  notes: Note[];
}

type Cell = string | null;

/** Spec §6.6 CSV columns, and how each row fills them. */
const CSV: {
  [K in ReportSection]: { columns: string[]; row: (r: SectionRows[K][number]) => Cell[] };
} = {
  tasks: {
    columns: [
      'date',
      'title',
      'description',
      'category',
      'status',
      'priority',
      'createdAt',
      'updatedAt',
    ],
    row: (t) => [
      t.date,
      t.title,
      t.description,
      t.category,
      t.status,
      t.priority,
      t.createdAt,
      t.updatedAt,
    ],
  },
  issues: {
    columns: [
      'date',
      'title',
      'description',
      'severity',
      'status',
      'resolutionNotes',
      'resolvedAt',
      'createdAt',
      'updatedAt',
    ],
    row: (i) => [
      i.date,
      i.title,
      i.description,
      i.severity,
      i.status,
      i.resolutionNotes,
      i.resolvedAt,
      i.createdAt,
      i.updatedAt,
    ],
  },
  feedback: {
    columns: ['date', 'subject', 'type', 'details', 'createdAt', 'updatedAt'],
    row: (f) => [f.date, f.subject, f.type, f.details, f.createdAt, f.updatedAt],
  },
  notes: {
    columns: ['date', 'title', 'content', 'tags', 'createdAt', 'updatedAt'],
    row: (n) => [n.date, n.title, n.content, n.tags.join(';'), n.createdAt, n.updatedAt],
  },
};

// Spec §6.6 lists = + - @; tab and carriage return also start formulas in some spreadsheets.
const FORMULA_START = /^[=+\-@\t\r]/;

export function csvCell(value: Cell): string {
  if (value === null) return '';
  return FORMULA_START.test(value) ? `'${value}` : value;
}

/** UTF-8 with a BOM, so Excel reads non-ASCII text correctly. */
export function sectionCsv<K extends ReportSection>(section: K, rows: SectionRows[K]): Buffer {
  const { columns, row } = CSV[section];
  const body = stringify([columns, ...rows.map((r) => row(r as never).map(csvCell))]);
  return Buffer.from(`\uFEFF${body}`, 'utf8');
}

export async function zip(files: { name: string; content: Buffer }[]): Promise<Buffer> {
  const archive = archiver('zip');
  const chunks: Buffer[] = [];
  archive.on('data', (chunk: Buffer) => chunks.push(chunk));
  const ended = new Promise<void>((resolve, reject) => {
    archive.on('end', resolve);
    archive.on('error', reject);
  });
  for (const file of files) archive.append(file.content, { name: file.name });
  await archive.finalize();
  await ended;
  return Buffer.concat(chunks);
}

/** `onboarding-<owner-slug>-<type>-<from>_<to>.<ext>`; the slug is plain ASCII, safe in a header. */
export function reportFilename(
  ownerName: string,
  type: string,
  from: string,
  to: string,
  ext: string,
) {
  const slug =
    ownerName
      .normalize('NFKD')
      .replace(/[\u0300-\u036f]/g, '')
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, '-')
      .replace(/^-|-$/g, '') || 'user';
  return `onboarding-${slug}-${type}-${from}_${to}.${ext}`;
}
