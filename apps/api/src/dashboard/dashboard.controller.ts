import { Controller, Get, Inject, Query } from '@nestjs/common';
import { ApiBearerAuth, ApiQuery, ApiTags } from '@nestjs/swagger';
import { DashboardQuery, type DashboardResponse } from '@onboarding-diary/shared';
import { type AuthUser, CurrentUser } from '../auth/auth-user.js';
import { ZodValidationPipe } from '../common/zod-validation.pipe.js';
import { DashboardService } from './dashboard.service.js';

// A name with no runtime value, so decorator metadata reflects `Object` instead of the Zod
// schema (which Swagger would otherwise try to read as a DTO class).
type DashQuery = DashboardQuery;

/**
 * Spec §6.5. Recruits always get their own dashboard (`ownerId` ignored); managers and admins
 * get every recruit in scope, or one owner, who must be in scope (else 404).
 */
@ApiTags('dashboard')
@ApiBearerAuth()
@Controller('dashboard')
export class DashboardController {
  constructor(@Inject(DashboardService) private readonly dashboard: DashboardService) {}

  @Get()
  @ApiQuery({ name: 'ownerId', required: false })
  @ApiQuery({ name: 'from', required: false, example: '2026-12-01' })
  @ApiQuery({ name: 'to', required: false, example: '2026-12-31' })
  async get(
    @CurrentUser() user: AuthUser,
    @Query(new ZodValidationPipe(DashboardQuery)) query: DashQuery,
  ): Promise<DashboardResponse> {
    return { data: await this.dashboard.summary(user, query) };
  }
}
