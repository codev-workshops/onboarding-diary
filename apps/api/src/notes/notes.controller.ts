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
  CreateNoteRequest,
  NoteListQuery,
  type NoteListResponse,
  type NoteResponse,
  NoteSort,
  UpdateNoteRequest,
} from '@onboarding-diary/shared';
import { type AuthUser, CurrentUser, Roles } from '../auth/auth-user.js';
import { ApiZodBody } from '../common/api-body.js';
import { EntityIdPipe } from '../common/entity-id.pipe.js';
import { ZodValidationPipe } from '../common/zod-validation.pipe.js';
import { NotesService } from './notes.service.js';

// Type-only alias so decorator metadata doesn't point Swagger at the Zod schema.
type NoteQuery = NoteListQuery;

/** Spec §6.4, with the same guards and scope rule as tasks; `q` searches title and content. */
@ApiTags('notes')
@ApiBearerAuth()
@Controller('notes')
export class NotesController {
  constructor(@Inject(NotesService) private readonly notes: NotesService) {}

  @Get()
  @ApiQuery({ name: 'ownerId', required: false })
  @ApiQuery({ name: 'from', required: false, example: '2026-12-01' })
  @ApiQuery({ name: 'to', required: false, example: '2026-12-31' })
  @ApiQuery({ name: 'tag', required: false, example: 'architecture' })
  @ApiQuery({ name: 'q', required: false, example: 'kafka' })
  @ApiQuery({ name: 'sort', required: false, enum: NoteSort.options })
  @ApiQuery({ name: 'page', required: false, example: 1 })
  @ApiQuery({ name: 'pageSize', required: false, example: 20 })
  list(
    @CurrentUser() user: AuthUser,
    @Query(new ZodValidationPipe(NoteListQuery)) query: NoteQuery,
  ): Promise<NoteListResponse> {
    return this.notes.list(user, query);
  }

  @Post()
  @Roles('RECRUIT')
  @ApiZodBody(CreateNoteRequest)
  async create(
    @CurrentUser() user: AuthUser,
    @Body(new ZodValidationPipe(CreateNoteRequest)) body: CreateNoteRequest,
  ): Promise<NoteResponse> {
    return { data: await this.notes.create(user, body) };
  }

  @Get(':id')
  async get(
    @CurrentUser() user: AuthUser,
    @Param('id', EntityIdPipe) id: string,
  ): Promise<NoteResponse> {
    return { data: await this.notes.get(user, id) };
  }

  @Patch(':id')
  @Roles('RECRUIT')
  @ApiZodBody(UpdateNoteRequest)
  async update(
    @CurrentUser() user: AuthUser,
    @Param('id', EntityIdPipe) id: string,
    @Body(new ZodValidationPipe(UpdateNoteRequest)) body: UpdateNoteRequest,
  ): Promise<NoteResponse> {
    return { data: await this.notes.update(user, id, body) };
  }

  @Delete(':id')
  @Roles('RECRUIT')
  @HttpCode(204)
  remove(@CurrentUser() user: AuthUser, @Param('id', EntityIdPipe) id: string): Promise<void> {
    return this.notes.remove(user, id);
  }
}
