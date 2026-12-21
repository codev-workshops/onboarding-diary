import { HttpException, HttpStatus } from '@nestjs/common';
import type { ApiErrorCode, ApiErrorDetail } from '@onboarding-diary/shared';

export class ApiException extends HttpException {
  readonly code: ApiErrorCode;
  readonly details?: ApiErrorDetail[];

  constructor(status: HttpStatus, code: ApiErrorCode, message: string, details?: ApiErrorDetail[]) {
    super(message, status);
    this.code = code;
    this.details = details;
  }
}

export const validationError = (details: ApiErrorDetail[]) =>
  new ApiException(HttpStatus.BAD_REQUEST, 'VALIDATION_ERROR', 'Validation failed', details);

export const unauthenticated = (message = 'Authentication required') =>
  new ApiException(HttpStatus.UNAUTHORIZED, 'UNAUTHENTICATED', message);

export const forbidden = () =>
  new ApiException(
    HttpStatus.FORBIDDEN,
    'FORBIDDEN',
    'You do not have permission to perform this action',
  );

export const notFound = (message = 'Not found') =>
  new ApiException(HttpStatus.NOT_FOUND, 'NOT_FOUND', message);

export const invalidState = (message: string) =>
  new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, 'INVALID_STATE', message);
