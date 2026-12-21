import { Module } from '@nestjs/common';
import { DashboardModule } from '../dashboard/dashboard.module.js';
import { EntriesModule } from '../entries/entries.module.js';
import { ReportRateLimiter } from './report-rate-limiter.js';
import { ReportsController } from './reports.controller.js';
import { ReportsService } from './reports.service.js';

@Module({
  imports: [EntriesModule, DashboardModule],
  controllers: [ReportsController],
  providers: [ReportsService, ReportRateLimiter],
})
export class ReportsModule {}
