import { Body, Controller, Get, Inject, Param, Patch, Query } from '@nestjs/common';
import { ApiBearerAuth, ApiQuery, ApiTags } from '@nestjs/swagger';
import {
  RecruitListQuery,
  type RecruitListResponse,
  type RecruitResponse,
  UpdateUserRequest,
  UserListQuery,
  type UserListResponse,
  type UserResponse,
} from '@onboarding-diary/shared';
import { type AuthUser, CurrentUser, Roles } from '../auth/auth-user.js';
import { ApiZodBody } from '../common/api-body.js';
import { EntityIdPipe } from '../common/entity-id.pipe.js';
import { ZodValidationPipe } from '../common/zod-validation.pipe.js';
import { RecruitsService } from './recruits.service.js';
import { UsersService } from './users.service.js';

// Names with no runtime value, so decorator metadata reflects `Object` instead of the Zod
// schema (which Swagger would otherwise try to read as a DTO class).
type UserQuery = UserListQuery;
type RecruitQuery = RecruitListQuery;

/** Spec §6.3: user management, admins only. */
@ApiTags('users')
@ApiBearerAuth()
@Roles('ADMIN')
@Controller('users')
export class UsersController {
  constructor(@Inject(UsersService) private readonly users: UsersService) {}

  @Get()
  @ApiQuery({ name: 'q', required: false })
  @ApiQuery({ name: 'role', required: false, example: 'RECRUIT,MANAGER' })
  @ApiQuery({ name: 'isActive', required: false, enum: ['true', 'false'] })
  @ApiQuery({ name: 'managerId', required: false })
  @ApiQuery({ name: 'unassigned', required: false, enum: ['true'] })
  @ApiQuery({
    name: 'sort',
    required: false,
    enum: ['name:asc', 'createdAt:desc', 'startDate:desc'],
  })
  @ApiQuery({ name: 'page', required: false, example: 1 })
  @ApiQuery({ name: 'pageSize', required: false, example: 20 })
  list(@Query(new ZodValidationPipe(UserListQuery)) query: UserQuery): Promise<UserListResponse> {
    return this.users.list(query);
  }

  @Get(':id')
  async get(@Param('id', EntityIdPipe) id: string): Promise<UserResponse> {
    return { data: await this.users.get(id) };
  }

  @Patch(':id')
  @ApiZodBody(UpdateUserRequest)
  async update(
    @CurrentUser() user: AuthUser,
    @Param('id', EntityIdPipe) id: string,
    @Body(new ZodValidationPipe(UpdateUserRequest)) body: UpdateUserRequest,
  ): Promise<UserResponse> {
    return { data: await this.users.update(user, id, body) };
  }
}

/** Spec §6.3: recruit summaries. Managers see their assigned recruits; out of scope → 404. */
@ApiTags('recruits')
@ApiBearerAuth()
@Roles('MANAGER', 'ADMIN')
@Controller('recruits')
export class RecruitsController {
  constructor(@Inject(RecruitsService) private readonly recruits: RecruitsService) {}

  @Get()
  @ApiQuery({ name: 'q', required: false })
  @ApiQuery({ name: 'page', required: false, example: 1 })
  @ApiQuery({ name: 'pageSize', required: false, example: 20 })
  list(
    @CurrentUser() user: AuthUser,
    @Query(new ZodValidationPipe(RecruitListQuery)) query: RecruitQuery,
  ): Promise<RecruitListResponse> {
    return this.recruits.list(user, query);
  }

  @Get(':id')
  async get(
    @CurrentUser() user: AuthUser,
    @Param('id', EntityIdPipe) id: string,
  ): Promise<RecruitResponse> {
    return { data: await this.recruits.get(user, id) };
  }
}
