import { Controller, Get, Inject, Query, StreamableFile } from '@nestjs/common';
import { ApiBearerAuth, ApiProduces, ApiQuery, ApiTags } from '@nestjs/swagger';
import { ReportQuery, type ReportPreviewResponse } from '@onboarding-diary/shared';
import { type AuthUser, CurrentUser } from '../auth/auth-user.js';
import { ZodValidationPipe } from '../common/zod-validation.pipe.js';
import { ReportsService } from './reports.service.js';

// A name with no runtime value, so decorator metadata reflects `Object` instead of the Zod
// schema (which Swagger would otherwise try to read as a DTO class).
type RQuery = ReportQuery;

/**
 * Spec §6.6. Recruits report on themselves (`ownerId` ignored); managers and admins must pick
 * an owner in scope (else 404). `json` is the on-screen preview; `pdf`/`csv` are downloads.
 */
@ApiTags('reports')
@ApiBearerAuth()
@Controller('reports')
export class ReportsController {
  constructor(@Inject(ReportsService) private readonly reports: ReportsService) {}

  @Get()
  @ApiProduces('application/json', 'application/pdf', 'text/csv', 'application/zip')
  @ApiQuery({ name: 'ownerId', required: false })
  @ApiQuery({ name: 'from', required: true, example: '2026-12-01' })
  @ApiQuery({ name: 'to', required: true, example: '2026-12-31' })
  @ApiQuery({ name: 'type', required: true, enum: ['tasks', 'issues', 'feedback', 'combined'] })
  @ApiQuery({ name: 'includeNotes', required: false, example: 'false' })
  @ApiQuery({ name: 'format', required: true, enum: ['json', 'pdf', 'csv'] })
  async get(
    @CurrentUser() user: AuthUser,
    @Query(new ZodValidationPipe(ReportQuery)) query: RQuery,
  ): Promise<ReportPreviewResponse | StreamableFile> {
    if (query.format === 'json') return { data: await this.reports.preview(user, query) };
    const file = await this.reports.export(user, query);
    return new StreamableFile(file.content, {
      type: file.contentType,
      disposition: `attachment; filename="${file.filename}"`,
      length: file.content.length,
    });
  }
}
