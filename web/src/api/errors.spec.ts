import { describe, expect, it } from 'vitest';
import { ApiError, ErrorCode, isApiError, parseRetryAfter } from './errors';

function response(status: number, headers: Record<string, string> = {}): Response {
  return new Response(null, { status, headers });
}

describe('ApiError (API-C-5: problem details as one typed error)', () => {
  it('maps code, detail, status and field errors of a problem', () => {
    const error = ApiError.fromResponse(response(400), {
      code: 'VALIDATION_FAILED', detail: 'Invalid input.', status: 400, type: 'about:blank', instance: '/x',
      errors: [{ field: 'newPassword', code: 'PASSWORD_TOO_SHORT', message: 'At least 8 characters.' },
        { field: 'currentPassword', code: 'WRONG_PASSWORD', message: 'Wrong.' }],
    });
    expect(error).toMatchObject({ status: 400, code: 'VALIDATION_FAILED', detail: 'Invalid input.' });
    expect(error.errorsOf('newPassword').map((field) => field.code)).toEqual(['PASSWORD_TOO_SHORT']);
    expect(error.errorsOf('unknown')).toEqual([]);
    expect(error.retryAfterSeconds).toBeUndefined();
    expect(error.message).toBe('400 VALIDATION_FAILED');
  });

  it('Q-SEC-4: keeps the waiting time of Retry-After (429 LOGIN_LOCKED)', () => {
    const error = ApiError.fromResponse(response(429, { 'Retry-After': '300' }),
      { code: 'LOGIN_LOCKED', detail: 'Locked.' });
    expect(error.retryAfterSeconds).toBe(300);
    expect(error.fieldErrors).toEqual([]);
  });

  it('FM-BK-8, FM-BK-3: keeps what is missing and what stands in the way; else both are empty', () => {
    const unit = { id: 1, name: 'Gram', namePlural: 'Grams', abbreviation: 'g', decimals: 0, kind: 'WEIGHT' as const };
    const shortages = [{ field: 'lines[0].amount', available: { amount: 1, unit }, requested: { amount: 2, unit }, missing: { amount: 1, unit } }];
    const blockedBy = [{ id: 7, type: 'CONSUME', occurredAt: '2026-12-26T12:00:00Z' }];
    expect(ApiError.fromResponse(response(422), { code: 'INSUFFICIENT_STOCK', detail: 'x', shortages }))
      .toMatchObject({ shortages, blockedBy: [] });
    expect(ApiError.fromResponse(response(422), { code: 'REVERSAL_BLOCKED', detail: 'x', blockedBy }))
      .toMatchObject({ shortages: [], blockedBy });
  });

  it('a body that is no problem becomes UNEXPECTED_RESPONSE with the status', () => {
    expect(ApiError.fromResponse(response(502), '<html>Bad gateway</html>'))
      .toMatchObject({ status: 502, code: ErrorCode.UNEXPECTED_RESPONSE, detail: '' });
    expect(ApiError.fromResponse(response(500), null).code).toBe(ErrorCode.UNEXPECTED_RESPONSE);
  });

  it('a network failure has status 0 and code NETWORK', () => {
    expect(ApiError.network()).toMatchObject({ status: 0, code: ErrorCode.NETWORK });
  });

  it('isApiError checks the type and optionally the code', () => {
    const error = new ApiError(409, ErrorCode.CONCURRENT_MODIFICATION, 'Changed meanwhile.');
    expect(isApiError(error)).toBe(true);
    expect(isApiError(error, ErrorCode.CONCURRENT_MODIFICATION)).toBe(true);
    expect(isApiError(error, ErrorCode.FORBIDDEN)).toBe(false);
    expect(isApiError(new Error('x'))).toBe(false);
  });
});

describe('parseRetryAfter (RFC 9110)', () => {
  const now = new Date('2026-12-18T10:00:00Z');

  it('reads seconds and HTTP dates; ignores missing and invalid values', () => {
    expect(parseRetryAfter('120', now)).toBe(120);
    expect(parseRetryAfter(' 7 ', now)).toBe(7);
    expect(parseRetryAfter('Fri, 18 Dec 2026 10:05:00 GMT', now)).toBe(300);
    expect(parseRetryAfter('Fri, 18 Dec 2026 09:00:00 GMT', now)).toBe(0);
    expect(parseRetryAfter(null, now)).toBeUndefined();
    expect(parseRetryAfter('', now)).toBeUndefined();
    expect(parseRetryAfter('soon', now)).toBeUndefined();
  });
});
