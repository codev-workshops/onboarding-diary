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
  CreateTaskRequest,
  TaskListQuery,
  type TaskListResponse,
  type TaskResponse,
  UpdateTaskRequest,
} from '@onboarding-diary/shared';
import { type AuthUser, CurrentUser, Roles } from '../auth/auth-user.js';
import { ApiZodBody } from '../common/api-body.js';
import { EntityIdPipe } from '../common/entity-id.pipe.js';
import { ZodValidationPipe } from '../common/zod-validation.pipe.js';
import { TasksService } from './tasks.service.js';

// A name with no runtime value, so decorator metadata reflects `Object` instead of the Zod
// schema (which Swagger would otherwise try to read as a DTO class).
type TaskQuery = TaskListQuery;

/**
 * Spec §6.4. Reads follow the scope rule (out of scope → 404). Only recruits write, and only
 * their own tasks: other roles get 403, another recruit's task 404.
 */
@ApiTags('tasks')
@ApiBearerAuth()
@Controller('tasks')
export class TasksController {
  constructor(@Inject(TasksService) private readonly tasks: TasksService) {}

  @Get()
  @ApiQuery({ name: 'ownerId', required: false })
  @ApiQuery({ name: 'from', required: false, example: '2026-12-01' })
  @ApiQuery({ name: 'to', required: false, example: '2026-12-31' })
  @ApiQuery({ name: 'category', required: false, example: 'TRAINING,SETUP' })
  @ApiQuery({ name: 'status', required: false, example: 'TODO,IN_PROGRESS' })
  @ApiQuery({ name: 'priority', required: false, example: 'HIGH' })
  @ApiQuery({
    name: 'sort',
    required: false,
    enum: ['date:desc', 'date:asc', 'priority:desc', 'createdAt:desc'],
  })
  @ApiQuery({ name: 'page', required: false, example: 1 })
  @ApiQuery({ name: 'pageSize', required: false, example: 20 })
  list(
    @CurrentUser() user: AuthUser,
    @Query(new ZodValidationPipe(TaskListQuery)) query: TaskQuery,
  ): Promise<TaskListResponse> {
    return this.tasks.list(user, query);
  }

  @Post()
  @Roles('RECRUIT')
  @ApiZodBody(CreateTaskRequest)
  async create(
    @CurrentUser() user: AuthUser,
    @Body(new ZodValidationPipe(CreateTaskRequest)) body: CreateTaskRequest,
  ): Promise<TaskResponse> {
    return { data: await this.tasks.create(user, body) };
  }

  @Get(':id')
  async get(
    @CurrentUser() user: AuthUser,
    @Param('id', EntityIdPipe) id: string,
  ): Promise<TaskResponse> {
    return { data: await this.tasks.get(user, id) };
  }

  @Patch(':id')
  @Roles('RECRUIT')
  @ApiZodBody(UpdateTaskRequest)
  async update(
    @CurrentUser() user: AuthUser,
    @Param('id', EntityIdPipe) id: string,
    @Body(new ZodValidationPipe(UpdateTaskRequest)) body: UpdateTaskRequest,
  ): Promise<TaskResponse> {
    return { data: await this.tasks.update(user, id, body) };
  }

  @Delete(':id')
  @Roles('RECRUIT')
  @HttpCode(204)
  remove(@CurrentUser() user: AuthUser, @Param('id', EntityIdPipe) id: string): Promise<void> {
    return this.tasks.remove(user, id);
  }
}
