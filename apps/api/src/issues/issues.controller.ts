import {
  Body,
  Controller,
  Delete,
  Get,
  HttpCode,
  Inject,
  Param,
  Patch,
  Post,
  Query,
} from '@nestjs/common';
import { ApiBearerAuth, ApiQuery, ApiTags } from '@nestjs/swagger';
import {
  CreateIssueRequest,
  IssueListQuery,
  type IssueListResponse,
  type IssueResponse,
  IssueSort,
  UpdateIssueRequest,
} from '@onboarding-diary/shared';
import { type AuthUser, CurrentUser, Roles } from '../auth/auth-user.js';
import { ApiZodBody } from '../common/api-body.js';
import { EntityIdPipe } from '../common/entity-id.pipe.js';
import { ZodValidationPipe } from '../common/zod-validation.pipe.js';
import { IssuesService } from './issues.service.js';

// A name with no runtime value, so decorator metadata reflects `Object` instead of the Zod
// schema (which Swagger would otherwise try to read as a DTO class).
type IssueQuery = IssueListQuery;

/** Spec §6.4, same access rules as tasks: scoped reads, owner-only recruit writes. */
@ApiTags('issues')
@ApiBearerAuth()
@Controller('issues')
export class IssuesController {
  constructor(@Inject(IssuesService) private readonly issues: IssuesService) {}

  @Get()
  @ApiQuery({ name: 'ownerId', required: false })
  @ApiQuery({ name: 'from', required: false, example: '2026-12-01' })
  @ApiQuery({ name: 'to', required: false, example: '2026-12-31' })
  @ApiQuery({ name: 'status', required: false, example: 'OPEN,IN_PROGRESS' })
  @ApiQuery({ name: 'severity', required: false, example: 'HIGH,CRITICAL' })
  @ApiQuery({ name: 'sort', required: false, enum: IssueSort.options })
  @ApiQuery({ name: 'page', required: false, example: 1 })
  @ApiQuery({ name: 'pageSize', required: false, example: 20 })
  list(
    @CurrentUser() user: AuthUser,
    @Query(new ZodValidationPipe(IssueListQuery)) query: IssueQuery,
  ): Promise<IssueListResponse> {
    return this.issues.list(user, query);
  }

  @Post()
  @Roles('RECRUIT')
  @ApiZodBody(CreateIssueRequest)
  async create(
    @CurrentUser() user: AuthUser,
    @Body(new ZodValidationPipe(CreateIssueRequest)) body: CreateIssueRequest,
  ): Promise<IssueResponse> {
    return { data: await this.issues.create(user, body) };
  }

  @Get(':id')
  async get(
    @CurrentUser() user: AuthUser,
    @Param('id', EntityIdPipe) id: string,
  ): Promise<IssueResponse> {
    return { data: await this.issues.get(user, id) };
  }

  @Patch(':id')
  @Roles('RECRUIT')
  @ApiZodBody(UpdateIssueRequest)
  async update(
    @CurrentUser() user: AuthUser,
    @Param('id', EntityIdPipe) id: string,
    @Body(new ZodValidationPipe(UpdateIssueRequest)) body: UpdateIssueRequest,
  ): Promise<IssueResponse> {
    return { data: await this.issues.update(user, id, body) };
  }

  @Delete(':id')
  @Roles('RECRUIT')
  @HttpCode(204)
  remove(@CurrentUser() user: AuthUser, @Param('id', EntityIdPipe) id: string): Promise<void> {
    return this.issues.remove(user, id);
  }
}
