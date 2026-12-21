import { HttpStatus, Inject, Injectable } from '@nestjs/common';
import {
  REPORT_PREVIEW_ROWS,
  type ReportPreview,
  type ReportQuery,
  type ReportSection,
  reportSections,
  toIsoDate,
} from '@onboarding-diary/shared';
import type { AuthUser } from '../auth/auth-user.js';
import { ApiException, validationError } from '../common/api-exception.js';
import { DashboardService, type EntryWhere, entryWhere } from '../dashboard/dashboard.service.js';
import { PrismaService } from '../database/prisma.service.js';
import { EntryScopeService } from '../entries/entry-scope.service.js';
import { FEEDBACK_SELECT, toFeedback } from '../feedback/feedback.service.js';
import { ISSUE_SELECT, toIssue } from '../issues/issues.service.js';
import { NOTE_SELECT, toNote } from '../notes/notes.service.js';
import { TASK_SELECT, toTask } from '../tasks/tasks.service.js';
import { reportFilename, sectionCsv, type SectionRows, zip } from './report-files.js';
import { type ReportData, reportPdf } from './report-pdf.js';
import { ReportRateLimiter } from './report-rate-limiter.js';

// Reports read chronologically; `id` last keeps the order stable on ties.
const ORDER = [{ date: 'asc' }, { createdAt: 'asc' }, { id: 'asc' }] as const;

export interface ReportFile {
  filename: string;
  contentType: string;
  content: Buffer;
}

/** Spec §4.2 R6, §4.3 M4, §6.6. */
@Injectable()
export class ReportsService {
  constructor(
    @Inject(PrismaService) private readonly prisma: PrismaService,
    @Inject(EntryScopeService) private readonly scope: EntryScopeService,
    @Inject(DashboardService) private readonly dashboard: DashboardService,
    @Inject(ReportRateLimiter) private readonly limiter: ReportRateLimiter,
  ) {}

  preview(caller: AuthUser, query: ReportQuery): Promise<ReportPreview> {
    return this.build(caller, query, REPORT_PREVIEW_ROWS);
  }

  async export(caller: AuthUser, query: ReportQuery): Promise<ReportFile> {
    if (!this.limiter.tryExport(caller.id)) {
      throw new ApiException(
        HttpStatus.TOO_MANY_REQUESTS,
        'RATE_LIMITED',
        'Too many report downloads. Try again in a minute.',
      );
    }
    const report = await this.build(caller, query);
    const { owner, type, from, to } = report;
    const filename = (ext: string) => reportFilename(owner.name, type, from, to, ext);

    if (query.format === 'pdf') {
      return {
        filename: filename('pdf'),
        contentType: 'application/pdf',
        content: await reportPdf(report),
      };
    }
    const files = (Object.keys(report.sections) as ReportSection[]).map((key) => ({
      name: `${key}.csv`,
      content: sectionCsv(key, report.sections[key]!.rows),
    }));
    if (type !== 'combined') {
      return {
        filename: filename('csv'),
        contentType: 'text/csv; charset=utf-8',
        content: files[0]!.content,
      };
    }
    return { filename: filename('zip'), contentType: 'application/zip', content: await zip(files) };
  }

  private async build(caller: AuthUser, query: ReportQuery, limit?: number): Promise<ReportData> {
    const { from, to, type, includeNotes } = query;
    if (caller.role !== 'RECRUIT' && !query.ownerId) {
      throw validationError([{ field: 'ownerId', message: 'Choose a recruit' }]);
    }
    await this.scope.listOwnerWhere(caller, query.ownerId);
    const ownerId = caller.role === 'RECRUIT' ? caller.id : query.ownerId!;
    const where = entryWhere({ id: ownerId }, from, to);

    const [owner, summary, ...sections] = await Promise.all([
      this.prisma.user.findUniqueOrThrow({
        where: { id: ownerId },
        select: { id: true, name: true, department: true, startDate: true },
      }),
      this.dashboard.totals(where),
      ...reportSections(type, includeNotes).map(
        async (key) => [key, await this.section(key, where, limit)] as const,
      ),
    ]);

    return {
      owner: { ...owner, startDate: toIsoDate(owner.startDate) },
      from,
      to,
      type,
      includeNotes,
      summary,
      sections: Object.fromEntries(sections),
    };
  }

  private async section<K extends ReportSection>(
    key: K,
    where: EntryWhere,
    take?: number,
  ): Promise<{ total: number; rows: SectionRows[K] }> {
    const args = { where, orderBy: [...ORDER], take };
    const [total, rows] = await (async () => {
      switch (key) {
        case 'tasks':
          return Promise.all([
            this.prisma.taskEntry.count({ where }),
            this.prisma.taskEntry
              .findMany({ ...args, select: TASK_SELECT })
              .then((r) => r.map(toTask)),
          ]);
        case 'issues':
          return Promise.all([
            this.prisma.issueEntry.count({ where }),
            this.prisma.issueEntry
              .findMany({ ...args, select: ISSUE_SELECT })
              .then((r) => r.map(toIssue)),
          ]);
        case 'feedback':
          return Promise.all([
            this.prisma.feedbackNote.count({ where }),
            this.prisma.feedbackNote
              .findMany({ ...args, select: FEEDBACK_SELECT })
              .then((r) => r.map(toFeedback)),
          ]);
        default:
          return Promise.all([
            this.prisma.additionalNote.count({ where }),
            this.prisma.additionalNote
              .findMany({ ...args, select: NOTE_SELECT })
              .then((r) => r.map(toNote)),
          ]);
      }
    })();
    return { total, rows: rows as SectionRows[K] };
  }
}
