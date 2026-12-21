import { Module } from '@nestjs/common';
import { EntriesModule } from '../entries/entries.module.js';
import { TasksController } from './tasks.controller.js';
import { TasksService } from './tasks.service.js';

@Module({
  imports: [EntriesModule],
  controllers: [TasksController],
  providers: [TasksService],
})
export class TasksModule {}
