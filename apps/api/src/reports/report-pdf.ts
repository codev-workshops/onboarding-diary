import {
  FEEDBACK_TYPE_LABELS,
  ISSUE_SEVERITY_LABELS,
  ISSUE_STATUS_LABELS,
  IssueSeverity,
  PRIORITY_LABELS,
  REPORT_TYPE_LABELS,
  type ReportPreview,
  type ReportSection,
  TASK_CATEGORY_LABELS,
  TASK_STATUS_LABELS,
} from '@onboarding-diary/shared';
import { createRequire } from 'node:module';
import { dirname, join } from 'node:path';
import pdfmake from 'pdfmake';
import type { Content, TableCell } from 'pdfmake';
import type { SectionRows } from './report-files.js';

// DejaVu Sans rather than PDF's built-in fonts (or pdfmake's Roboto subset), which only cover
// Latin text and would garble characters such as "→" in entries.
const FONT_DIR = join(
  dirname(createRequire(import.meta.url).resolve('dejavu-fonts-ttf/package.json')),
  'ttf',
);
const DEJAVU = {
  normal: join(FONT_DIR, 'DejaVuSans.ttf'),
  bold: join(FONT_DIR, 'DejaVuSans-Bold.ttf'),
  italics: join(FONT_DIR, 'DejaVuSans-Oblique.ttf'),
  bolditalics: join(FONT_DIR, 'DejaVuSans-BoldOblique.ttf'),
};
const FONT_FILES = new Set(Object.values(DEJAVU));
pdfmake.setFonts({ DejaVuSans: DEJAVU });
// Only the font files are ever read: no remote or other local files (e.g. images).
pdfmake.setUrlAccessPolicy(() => false);
pdfmake.setLocalAccessPolicy((path) => FONT_FILES.has(path));

export type ReportData = Omit<ReportPreview, 'sections'> & {
  sections: { [K in ReportSection]?: { total: number; rows: SectionRows[K] } };
};

const SECTION_TITLES: Record<ReportSection, string> = {
  tasks: 'Tasks',
  issues: 'Issues',
  feedback: 'Feedback',
  notes: 'Additional notes',
};

const TABLES: {
  [K in ReportSection]: {
    headers: string[];
    widths: (string | number)[];
    row: (r: SectionRows[K][number]) => TableCell[];
  };
} = {
  tasks: {
    headers: ['Date', 'Title', 'Category', 'Status', 'Priority'],
    widths: [60, '*', 75, 65, 50],
    row: (t) => [
      t.date,
      { text: [{ text: t.title, bold: true }, t.description ? `\n${t.description}` : ''] },
      TASK_CATEGORY_LABELS[t.category],
      TASK_STATUS_LABELS[t.status],
      PRIORITY_LABELS[t.priority],
    ],
  },
  issues: {
    headers: ['Date', 'Issue', 'Severity', 'Status'],
    widths: [60, '*', 55, 70],
    row: (i) => [
      i.date,
      {
        text: [
          { text: i.title, bold: true },
          `\n${i.description}`,
          i.resolutionNotes ? { text: `\nResolution: ${i.resolutionNotes}`, italics: true } : '',
        ],
      },
      ISSUE_SEVERITY_LABELS[i.severity],
      ISSUE_STATUS_LABELS[i.status],
    ],
  },
  feedback: {
    headers: ['Date', 'Feedback', 'Type'],
    widths: [60, '*', 70],
    row: (f) => [
      f.date,
      { text: [{ text: f.subject, bold: true }, `\n${f.details}`] },
      FEEDBACK_TYPE_LABELS[f.type],
    ],
  },
  notes: {
    headers: ['Date', 'Note', 'Tags'],
    widths: [60, '*', 90],
    row: (n) => [
      n.date,
      { text: [{ text: n.title, bold: true }, `\n${n.content}`] },
      n.tags.join(', '),
    ],
  },
};

function sectionContent<K extends ReportSection>(
  key: K,
  { total, rows }: { total: number; rows: SectionRows[K] },
): Content[] {
  const { headers, widths, row } = TABLES[key];
  return [
    { text: `${SECTION_TITLES[key]} (${total})`, style: 'heading', pageBreak: 'before' },
    rows.length === 0
      ? { text: 'No entries in this range.', italics: true }
      : {
          table: {
            headerRows: 1,
            widths,
            body: [
              headers.map((h) => ({ text: h, bold: true, fillColor: '#eef2ff' })),
              ...rows.map((r) => row(r as never)),
            ],
          },
          layout: 'lightHorizontalLines',
        },
  ];
}

/** Spec §6.6: a summary cover page, then one table per included section. */
export function reportPdf(report: ReportData): Promise<Buffer> {
  const { owner, from, to, type, summary, sections } = report;
  const { counts, taskCompletion, openIssues } = summary;
  const severities = IssueSeverity.options
    .map((s) => `${ISSUE_SEVERITY_LABELS[s]} ${openIssues.bySeverity[s]}`)
    .join(', ');
  const facts: [string, string][] = [
    ['Department', owner.department],
    ['Start date', owner.startDate],
    ['Range', `${from} to ${to}`],
    ['Report', REPORT_TYPE_LABELS[type]],
    [
      'Entries',
      `${counts.tasks} tasks, ${counts.issues} issues, ${counts.feedback} feedback, ${counts.notes} notes`,
    ],
    [
      'Task completion',
      `${taskCompletion.done}/${taskCompletion.total} done (${taskCompletion.pct}%)`,
    ],
    ['Open issues', `${openIssues.total} (${severities})`],
  ];

  return pdfmake
    .createPdf({
      info: { title: `Onboarding report: ${owner.name}` },
      pageSize: 'A4',
      pageMargins: [40, 50, 40, 50],
      defaultStyle: { font: 'DejaVuSans', fontSize: 9 },
      styles: {
        title: { fontSize: 20, bold: true, margin: [0, 0, 0, 4] },
        subtitle: { fontSize: 13, margin: [0, 0, 0, 16] },
        heading: { fontSize: 14, bold: true, margin: [0, 0, 0, 8] },
      },
      footer: (page, pages) => ({
        text: `${owner.name} · ${from} to ${to} · page ${page} of ${pages}`,
        alignment: 'center',
        fontSize: 8,
        color: '#64748b',
      }),
      content: [
        { text: 'Onboarding report', style: 'title' },
        { text: owner.name, style: 'subtitle' },
        {
          table: {
            widths: [100, '*'],
            body: facts.map(([label, value]) => [{ text: label, bold: true }, value]),
          },
          layout: 'noBorders',
        },
        ...Object.entries(sections).flatMap(([key, section]) =>
          sectionContent(key as ReportSection, section as never),
        ),
      ],
    })
    .getBuffer();
}
