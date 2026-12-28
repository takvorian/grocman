import type { BlockingRecord, FieldError, Problem, Shortage } from './generated/types.gen';

/** Stable error codes of the server (backend ErrorCodes) the web client reacts to. */
export const ErrorCode = {
  UNAUTHENTICATED: 'UNAUTHENTICATED',
  FORBIDDEN: 'FORBIDDEN',
  CSRF_TOKEN_INVALID: 'CSRF_TOKEN_INVALID',
  PASSWORD_CHANGE_REQUIRED: 'PASSWORD_CHANGE_REQUIRED',
  INVALID_CREDENTIALS: 'INVALID_CREDENTIALS',
  LOGIN_LOCKED: 'LOGIN_LOCKED',
  VALIDATION_FAILED: 'VALIDATION_FAILED',
  CONCURRENT_MODIFICATION: 'CONCURRENT_MODIFICATION',
  NOT_FOUND: 'NOT_FOUND',
  /** Client side: the server could not be reached. */
  NETWORK: 'NETWORK',
  /** Client side: the server did not answer within the request timeout (shown like NETWORK). */
  TIMEOUT: 'TIMEOUT',
  /** Client side: the request was cancelled (page left, superseded); nothing to show. */
  ABORTED: 'ABORTED',
  /** Client side: an answer that is neither a problem nor the expected JSON (a proxy's error page, an empty 200). */
  UNEXPECTED_RESPONSE: 'UNEXPECTED_RESPONSE',
} as const;

const NETWORK_STATUS = 0;
const RETRY_AFTER_HEADER = 'Retry-After';
const MILLISECONDS_PER_SECOND = 1000;

/**
 * Every failed call of the API wrapper (API-C-5): the problem details of the server as one typed error. `detail` and the
 * field messages are plain text in the language of the request (D20): show them as text, never as HTML.
 */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly detail: string;
  readonly fieldErrors: readonly FieldError[];
  /** Seconds to wait before trying again, where the server sent Retry-After (429 LOGIN_LOCKED). */
  readonly retryAfterSeconds: number | undefined;
  /** FM-BK-8: the amounts of a booking that are not in stock, one per amount concerned; else empty. */
  readonly shortages: readonly Shortage[];
  /** FM-BK-3: the records that stand in the way (`REVERSAL_BLOCKED`: the later transactions, oldest first); else empty. */
  readonly blockedBy: readonly BlockingRecord[];

  constructor(status: number, code: string, detail: string, fieldErrors: readonly FieldError[] = [],
    retryAfterSeconds?: number, { shortages = [], blockedBy = [] }: Pick<Problem, 'shortages' | 'blockedBy'> = {}) {
    super(`${status} ${code}`);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.detail = detail;
    this.fieldErrors = fieldErrors;
    this.retryAfterSeconds = retryAfterSeconds;
    this.shortages = shortages;
    this.blockedBy = blockedBy;
  }

  /** The field errors of one field (`items[0].amount`), to show at that field (W00.7). */
  errorsOf(field: string): readonly FieldError[] {
    return this.fieldErrors.filter((error) => error.field === field);
  }

  /** The server could not be reached. */
  static network(): ApiError {
    return new ApiError(NETWORK_STATUS, ErrorCode.NETWORK, '');
  }

  /** No answer within the request timeout. */
  static timeout(): ApiError {
    return new ApiError(NETWORK_STATUS, ErrorCode.TIMEOUT, '');
  }

  /** The request was cancelled before an answer arrived. */
  static aborted(): ApiError {
    return new ApiError(NETWORK_STATUS, ErrorCode.ABORTED, '');
  }

  /** A successful status whose body is not what the operation returns. */
  static unexpected(status: number): ApiError {
    return new ApiError(status, ErrorCode.UNEXPECTED_RESPONSE, '');
  }

  /** Maps a failed response and its parsed body (if any) to the error. */
  static fromResponse(response: Response, body: unknown, now: Date = new Date()): ApiError {
    const retryAfter = parseRetryAfter(response.headers.get(RETRY_AFTER_HEADER), now);
    if (!isProblem(body)) {
      return new ApiError(response.status, ErrorCode.UNEXPECTED_RESPONSE, '', [], retryAfter);
    }
    return new ApiError(response.status, body.code, body.detail, body.errors ?? [], retryAfter, body);
  }
}

export function isApiError(error: unknown, code?: string): error is ApiError {
  return error instanceof ApiError && (code === undefined || error.code === code);
}

function isProblem(body: unknown): body is Problem {
  if (typeof body !== 'object' || body === null) {
    return false;
  }
  const candidate = body as Partial<Problem>;
  return typeof candidate.code === 'string' && typeof candidate.detail === 'string';
}

/** RFC 9110 Retry-After: delay in seconds or an HTTP date. */
export function parseRetryAfter(value: string | null, now: Date): number | undefined {
  if (value === null || value.trim() === '') {
    return undefined;
  }
  if (/^\d+$/.test(value.trim())) {
    return Number(value.trim());
  }
  const date = Date.parse(value);
  if (Number.isNaN(date)) {
    return undefined;
  }
  return Math.max(0, Math.ceil((date - now.getTime()) / MILLISECONDS_PER_SECOND));
}
