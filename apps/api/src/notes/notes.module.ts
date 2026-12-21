import { Module } from '@nestjs/common';
import { EntriesModule } from '../entries/entries.module.js';
import { NotesController } from './notes.controller.js';
import { NotesService } from './notes.service.js';

@Module({
  imports: [EntriesModule],
  controllers: [NotesController],
  providers: [NotesService],
})
export class NotesModule {}
