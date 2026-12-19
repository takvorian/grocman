import { client } from './generated/client.gen';
import { ApiError, ErrorCode } from './errors';
import { createTransport, type Fetch } from './transport';

const UNAUTHORIZED_STATUS = 401;
const FORBIDDEN_STATUS = 403;
const NOT_MODIFIED_STATUS = 304;
const NO_CONTENT_STATUS = 204;
const JSON_CONTENT_TYPE = /^application\/([a-z0-9.+-]+\+)?json(;|$)/i;
const IF_MATCH_HEADER = 'If-Match';

/** Reactions of the application to answers that concern the session rather than the single call. */
export interface ApiEvents {
  /** 401 (with or without a problem body): the session ended (expired or signed out elsewhere); show sign-in. */
  onUnauthenticated(): void;
  /** 403 PASSWORD_CHANGE_REQUIRED: the user must change the password first (W01.3). */
  onPasswordChangeRequired(): void;
}

export interface ApiSettings {
  /** The language of the user interface; sent as Accept-Language. */
  language(): string | undefined;
  events: ApiEvents;
  /** For tests: the network function. */
  fetch?: Fetch;
  /** For tests: the origin of the API. */
  origin?: string;
}

const NO_EVENTS: ApiEvents = { onUnauthenticated: () => undefined, onPasswordChangeRequired: () => undefined };
let events: ApiEvents = NO_EVENTS;

/** Configures the generated client once at start: every operation of `api` then goes through the transport. */
export function configureApi(settings: ApiSettings): void {
  const origin = settings.origin ?? globalThis.location.origin;
  const send = settings.fetch ?? ((request: Request) => globalThis.fetch(request));
  events = settings.events;
  const transport = createTransport({ language: () => settings.language(), origin }, send);
  client.setConfig({
    baseUrl: origin,
    credentials: 'same-origin',
    throwOnError: false,
    fetch: (input: RequestInfo | URL, init?: RequestInit) => transport(new Request(input, init)),
  });
}

/** What an operation of the generated client resolves to (with `throwOnError: false`). */
export interface Outcome<T> {
  data?: T;
  error?: unknown;
  response?: Response;
}

export interface ConditionalResult<T> {
  /** Absent when the server answered 304 Not Modified. */
  data: T | undefined;
  response: Response;
}

/**
 * Awaits an operation of `api` and returns its data, or throws {@link ApiError}: the server's problem, NETWORK (not
 * reachable), ABORTED (cancelled) or UNEXPECTED_RESPONSE (a success without the expected JSON body). Session answers
 * (401, 403 PASSWORD_CHANGE_REQUIRED) are also reported to the {@link ApiEvents}.
 */
export async function call<T>(operation: Promise<Outcome<T>>): Promise<T> {
  const { data } = await settle(operation, false);
  return data as T;
}

/** Like {@link call} for conditional requests (If-None-Match): 304 is a result without data, not an error. */
export async function callConditional<T>(operation: Promise<Outcome<T>>): Promise<ConditionalResult<T>> {
  return settle(operation, true);
}

/** The If-Match header with the version of an entity (API-C-6): for DELETE, which has no body for `version`. */
export function ifMatch(version: number): Record<string, string> {
  return { [IF_MATCH_HEADER]: `"${version}"` };
}

async function settle<T>(operation: Promise<Outcome<T>>, acceptNotModified: boolean): Promise<ConditionalResult<T>> {
  const { data, error, response } = await operation;
  if (response === undefined) {
    throw isAbort(error) ? ApiError.aborted() : ApiError.network();
  }
  if (acceptNotModified && response.status === NOT_MODIFIED_STATUS) {
    return { data: undefined, response };
  }
  if (response.ok) {
    // The generated client reports a body it could not parse as error, and returns any other body as it came.
    if (error !== undefined || !hasExpectedBody(response)) {
      throw ApiError.unexpected(response.status);
    }
    return { data, response };
  }
  const failure = ApiError.fromResponse(response, error);
  report(failure);
  throw failure;
}

/** Every operation of the contract answers JSON, or nothing (204). */
function hasExpectedBody(response: Response): boolean {
  return response.status === NO_CONTENT_STATUS || response.headers.get('Content-Length') === '0'
    || JSON_CONTENT_TYPE.test(response.headers.get('Content-Type') ?? '');
}

function isAbort(error: unknown): boolean {
  return typeof error === 'object' && error !== null && (error as { name?: unknown }).name === 'AbortError';
}

/** A 401 ends the session, also without problem body (a proxy); a failed sign-in (INVALID_CREDENTIALS) does not. */
function endsSession(failure: ApiError): boolean {
  return failure.status === UNAUTHORIZED_STATUS
    && (failure.code === ErrorCode.UNAUTHENTICATED || failure.code === ErrorCode.UNEXPECTED_RESPONSE);
}

function report(failure: ApiError): void {
  if (endsSession(failure)) {
    events.onUnauthenticated();
  } else if (failure.status === FORBIDDEN_STATUS && failure.code === ErrorCode.PASSWORD_CHANGE_REQUIRED) {
    events.onPasswordChangeRequired();
  }
}
