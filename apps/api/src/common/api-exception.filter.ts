import {
  type ArgumentsHost,
  Catch,
  type ExceptionFilter,
  HttpException,
  Logger,
} from '@nestjs/common';
import type { ApiErrorBody, ApiErrorCode } from '@onboarding-diary/shared';
import type { Response } from 'express';
import { ApiException } from './api-exception.js';

const CODE_BY_STATUS: Partial<Record<number, ApiErrorCode>> = {
  400: 'VALIDATION_ERROR',
  401: 'UNAUTHENTICATED',
  403: 'FORBIDDEN',
  404: 'NOT_FOUND',
  413: 'PAYLOAD_TOO_LARGE',
  429: 'RATE_LIMITED',
};

const INTERNAL_ERROR = {
  status: 500,
  body: { error: { code: 'INTERNAL_ERROR', message: 'Internal server error' } },
} as const satisfies { status: number; body: ApiErrorBody };

/** Maps any thrown value to the `{ error: { code, message, details? } }` envelope (spec §6.1). */
export function toErrorResponse(exception: unknown): { status: number; body: ApiErrorBody } {
  if (exception instanceof ApiException) {
    const { code, message, details } = exception;
    return { status: exception.getStatus(), body: { error: { code, message, details } } };
  }

  // HttpExceptions thrown by Nest, and body-parser errors (invalid JSON, body too large),
  // which carry an http-errors `status` and `expose` flag.
  const status =
    exception instanceof HttpException
      ? exception.getStatus()
      : (exception as { expose?: boolean; status?: number } | null)?.expose
        ? (exception as { status: number }).status
        : undefined;
  const code = status === undefined ? undefined : CODE_BY_STATUS[status];
  if (status === undefined || code === undefined) return INTERNAL_ERROR;

  return { status, body: { error: { code, message: (exception as Error).message } } };
}

@Catch()
export class ApiExceptionFilter implements ExceptionFilter {
  private readonly logger = new Logger(ApiExceptionFilter.name);

  catch(exception: unknown, host: ArgumentsHost): void {
    const { status, body } = toErrorResponse(exception);
    if (status >= 500) {
      this.logger.error(exception instanceof Error ? exception.stack : String(exception));
    }
    host.switchToHttp().getResponse<Response>().status(status).json(body);
  }
}
