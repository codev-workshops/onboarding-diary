import { Body, Controller, Get, HttpCode, Inject, Patch, Post, Res } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { ApiBearerAuth, ApiTags } from '@nestjs/swagger';
import {
  ChangePasswordRequest,
  type MeResponse,
  type RefreshResponse,
  UpdateMeRequest,
} from '@onboarding-diary/shared';
import type { Response } from 'express';
import { ApiZodBody } from '../common/api-body.js';
import { ZodValidationPipe } from '../common/zod-validation.pipe.js';
import type { Env } from '../config.js';
import { type AuthUser, CurrentUser } from './auth-user.js';
import { AuthService } from './auth.service.js';
import { setRefreshCookie } from './refresh-cookie.js';

@ApiTags('me')
@ApiBearerAuth()
@Controller('me')
export class MeController {
  private readonly secureCookies: boolean;

  constructor(
    @Inject(AuthService) private readonly auth: AuthService,
    @Inject(ConfigService) config: ConfigService<Env, true>,
  ) {
    this.secureCookies = config.get('NODE_ENV', { infer: true }) !== 'development';
  }

  @Get()
  async get(@CurrentUser() user: AuthUser): Promise<MeResponse> {
    return { data: await this.auth.getMe(user.id) };
  }

  @Patch()
  @ApiZodBody(UpdateMeRequest)
  async update(
    @CurrentUser() user: AuthUser,
    @Body(new ZodValidationPipe(UpdateMeRequest)) body: UpdateMeRequest,
  ): Promise<MeResponse> {
    return { data: await this.auth.updateMe(user.id, body) };
  }

  /** Signs out every other session; this client gets a new access token and refresh cookie. */
  @Post('password')
  @HttpCode(200)
  @ApiZodBody(ChangePasswordRequest)
  async changePassword(
    @CurrentUser() user: AuthUser,
    @Body(new ZodValidationPipe(ChangePasswordRequest)) body: ChangePasswordRequest,
    @Res({ passthrough: true }) res: Response,
  ): Promise<RefreshResponse> {
    const { accessToken, refreshToken } = await this.auth.changePassword(user.id, body);
    setRefreshCookie(res, refreshToken, this.secureCookies);
    return { accessToken };
  }
}
