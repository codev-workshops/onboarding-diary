import { Controller, Get } from '@nestjs/common';
import { ApiOkResponse, ApiTags } from '@nestjs/swagger';
import type { HealthResponse } from '@onboarding-diary/shared';

export const SERVICE_NAME = 'onboarding-diary-api';

@ApiTags('health')
@Controller('health')
export class HealthController {
  @Get()
  @ApiOkResponse({ description: 'The API process is up' })
  check(): HealthResponse {
    return {
      status: 'ok',
      service: SERVICE_NAME,
      version: process.env.npm_package_version ?? '0.0.0',
      uptimeSeconds: process.uptime(),
      timestamp: new Date().toISOString(),
    };
  }
}
