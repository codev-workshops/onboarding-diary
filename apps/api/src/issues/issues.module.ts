import { Module } from '@nestjs/common';
import { EntriesModule } from '../entries/entries.module.js';
import { IssuesController } from './issues.controller.js';
import { IssuesService } from './issues.service.js';

@Module({
  imports: [EntriesModule],
  controllers: [IssuesController],
  providers: [IssuesService],
})
export class IssuesModule {}
