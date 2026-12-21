import type { NestExpressApplication } from '@nestjs/platform-express';
import { Test } from '@nestjs/testing';
import { HealthResponse } from '@onboarding-diary/shared';
import request from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { AppModule } from '../src/app.module.js';
import { setupApp } from '../src/setup-app.js';

describe('GET /api/v1/health', () => {
  let app: NestExpressApplication;

  beforeAll(async () => {
    const moduleRef = await Test.createTestingModule({ imports: [AppModule] }).compile();
    app = moduleRef.createNestApplication<NestExpressApplication>();
    setupApp(app);
    await app.init();
  });

  afterAll(async () => {
    await app.close();
  });

  it('returns 200 with a valid health payload', async () => {
    const res = await request(app.getHttpServer()).get('/api/v1/health').expect(200);

    expect(HealthResponse.parse(res.body)).toMatchObject({
      status: 'ok',
      service: 'onboarding-diary-api',
    });
  });

  it('returns 404 for routes outside the API prefix', async () => {
    await request(app.getHttpServer()).get('/health').expect(404);
  });
});
