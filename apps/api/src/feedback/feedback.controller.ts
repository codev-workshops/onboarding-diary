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
  CreateFeedbackRequest,
  FeedbackListQuery,
  type FeedbackListResponse,
  type FeedbackResponse,
  FeedbackSort,
  UpdateFeedbackRequest,
} from '@onboarding-diary/shared';
import { type AuthUser, CurrentUser, Roles } from '../auth/auth-user.js';
import { ApiZodBody } from '../common/api-body.js';
import { EntityIdPipe } from '../common/entity-id.pipe.js';
import { ZodValidationPipe } from '../common/zod-validation.pipe.js';
import { FeedbackService } from './feedback.service.js';

// Type-only alias so decorator metadata doesn't point Swagger at the Zod schema.
type FeedbackQuery = FeedbackListQuery;

/** Spec §6.4, with the same guards and scope rule as tasks. */
@ApiTags('feedback')
@ApiBearerAuth()
@Controller('feedback')
export class FeedbackController {
  constructor(@Inject(FeedbackService) private readonly feedback: FeedbackService) {}

  @Get()
  @ApiQuery({ name: 'ownerId', required: false })
  @ApiQuery({ name: 'from', required: false, example: '2026-12-01' })
  @ApiQuery({ name: 'to', required: false, example: '2026-12-31' })
  @ApiQuery({ name: 'type', required: false, example: 'SUGGESTION,CONCERN' })
  @ApiQuery({ name: 'sort', required: false, enum: FeedbackSort.options })
  @ApiQuery({ name: 'page', required: false, example: 1 })
  @ApiQuery({ name: 'pageSize', required: false, example: 20 })
  list(
    @CurrentUser() user: AuthUser,
    @Query(new ZodValidationPipe(FeedbackListQuery)) query: FeedbackQuery,
  ): Promise<FeedbackListResponse> {
    return this.feedback.list(user, query);
  }

  @Post()
  @Roles('RECRUIT')
  @ApiZodBody(CreateFeedbackRequest)
  async create(
    @CurrentUser() user: AuthUser,
    @Body(new ZodValidationPipe(CreateFeedbackRequest)) body: CreateFeedbackRequest,
  ): Promise<FeedbackResponse> {
    return { data: await this.feedback.create(user, body) };
  }

  @Get(':id')
  async get(
    @CurrentUser() user: AuthUser,
    @Param('id', EntityIdPipe) id: string,
  ): Promise<FeedbackResponse> {
    return { data: await this.feedback.get(user, id) };
  }

  @Patch(':id')
  @Roles('RECRUIT')
  @ApiZodBody(UpdateFeedbackRequest)
  async update(
    @CurrentUser() user: AuthUser,
    @Param('id', EntityIdPipe) id: string,
    @Body(new ZodValidationPipe(UpdateFeedbackRequest)) body: UpdateFeedbackRequest,
  ): Promise<FeedbackResponse> {
    return { data: await this.feedback.update(user, id, body) };
  }

  @Delete(':id')
  @Roles('RECRUIT')
  @HttpCode(204)
  remove(@CurrentUser() user: AuthUser, @Param('id', EntityIdPipe) id: string): Promise<void> {
    return this.feedback.remove(user, id);
  }
}
