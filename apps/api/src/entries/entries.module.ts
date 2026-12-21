import { Module } from '@nestjs/common';
import { EntryScopeService } from './entry-scope.service.js';

@Module({ providers: [EntryScopeService], exports: [EntryScopeService] })
export class EntriesModule {}
