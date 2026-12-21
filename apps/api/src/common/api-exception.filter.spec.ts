import { NotFoundException } from '@nestjs/common';
import { describe, expect, it } from 'vitest';
import { validationError } from './api-exception.js';
import { toErrorResponse } from './api-exception.filter.js';

describe('toErrorResponse', () => {
  it('keeps code and details of ApiExceptions', () => {
    const details = [{ field: 'title', message: 'Required' }];
    expect(toErrorResponse(validationError(details))).toEqual({
      status: 400,
      body: { error: { code: 'VALIDATION_ERROR', message: 'Validation failed', details } },
    });
  });

  it('maps Nest HttpExceptions by status', () => {
    expect(toErrorResponse(new NotFoundException('Cannot GET /x'))).toEqual({
      status: 404,
      body: { error: { code: 'NOT_FOUND', message: 'Cannot GET /x' } },
    });
  });

  it('maps exposed body-parser errors', () => {
    const tooLarge = Object.assign(new Error('request entity too large'), {
      status: 413,
      expose: true,
    });
    expect(toErrorResponse(tooLarge).body.error.code).toBe('PAYLOAD_TOO_LARGE');
  });

  it('hides unexpected errors behind a generic 500', () => {
    expect(toErrorResponse(new Error('db password is hunter2'))).toEqual({
      status: 500,
      body: { error: { code: 'INTERNAL_ERROR', message: 'Internal server error' } },
    });
  });
});
