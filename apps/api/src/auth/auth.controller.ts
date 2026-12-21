import { Body, Controller, HttpCode, Inject, Ip, Post, Req, Res } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { ApiCookieAuth, ApiTags } from '@nestjs/swagger';
import {
  type AuthResponse,
  LoginRequest,
  type RefreshResponse,
  SignupRequest,
} from '@onboarding-diary/shared';
import type { Request, Response } from 'express';
import { ApiZodBody } from '../common/api-body.js';
import { ZodValidationPipe } from '../common/zod-validation.pipe.js';
import type { Env } from '../config.js';
import { Public } from './auth-user.js';
import { AuthService, type Session } from './auth.service.js';
import { clearRefreshCookie, readRefreshCookie, setRefreshCookie } from './refresh-cookie.js';

@ApiTags('auth')
@Public()
@Controller('auth')
export class AuthController {
  private readonly secureCookies: boolean;

  constructor(
    @Inject(AuthService) private readonly auth: AuthService,
    @Inject(ConfigService) config: ConfigService<Env, true>,
  ) {
    this.secureCookies = config.get('NODE_ENV', { infer: true }) !== 'development';
  }

  @Post('signup')
  @ApiZodBody(SignupRequest)
  async signup(
    @Body(new ZodValidationPipe(SignupRequest)) body: SignupRequest,
    @Res({ passthrough: true }) res: Response,
  ): Promise<AuthResponse> {
    return this.respondWithSession(res, await this.auth.signup(body));
  }

  @Post('login')
  @HttpCode(200)
  @ApiZodBody(LoginRequest)
  async login(
    @Body(new ZodValidationPipe(LoginRequest)) body: LoginRequest,
    @Ip() ip: string,
    @Res({ passthrough: true }) res: Response,
  ): Promise<AuthResponse> {
    return this.respondWithSession(res, await this.auth.login(body, ip));
  }

  @Post('refresh')
  @HttpCode(200)
  @ApiCookieAuth()
  async refresh(
    @Req() req: Request,
    @Res({ passthrough: true }) res: Response,
  ): Promise<RefreshResponse> {
    try {
      const { accessToken, refreshToken } = await this.auth.refresh(readRefreshCookie(req));
      setRefreshCookie(res, refreshToken, this.secureCookies);
      return { accessToken };
    } catch (error) {
      clearRefreshCookie(res, this.secureCookies);
      throw error;
    }
  }

  /** Public so a client whose access token already expired can still end its session. */
  @Post('logout')
  @HttpCode(204)
  @ApiCookieAuth()
  async logout(@Req() req: Request, @Res({ passthrough: true }) res: Response): Promise<void> {
    await this.auth.logout(readRefreshCookie(req));
    clearRefreshCookie(res, this.secureCookies);
  }

  private respondWithSession(res: Response, session: Session): AuthResponse {
    setRefreshCookie(res, session.refreshToken, this.secureCookies);
    return { accessToken: session.accessToken, user: session.user };
  }
}
