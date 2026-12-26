import { client } from './generated/client.gen';
import { ApiError, ErrorCode } from './errors';
import { createTransport, type Fetch } from './transport';

const UNAUTHORIZED_STATUS = 401;
const FORBIDDEN_STATUS = 403;
const NOT_MODIFIED_STATUS = 304;
const NO_CONTENT_STATUS = 204;
const JSON_CONTENT_TYPE = /^application\/([a-z0-9.+-]+\+)?json(;|$)/i;
const IF_MATCH_HEADER = 'If-Match';
/** A request without answer after this long fails with TIMEOUT (a hanging server never blocks a page for good). */
export const DEFAULT_REQUEST_TIMEOUT_MS = 30_000;
/** Carries a per-call timeout from {@link requestTimeout} to the transport; removed before the request is sent. */
const TIMEOUT_HEADER = 'X-Grocman-Request-Timeout';
const TIMEOUT_ERROR = 'TimeoutError';
const ABORT_ERROR = 'AbortError';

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
    fetch: (input: RequestInfo | URL, init?: RequestInit) => withTimeout(new Request(input, init), transport),
  });
}

/**
 * A per-call timeout instead of {@link DEFAULT_REQUEST_TIMEOUT_MS}, for long requests (uploads, export pages):
 * `api.uploadFile({ body, headers: requestTimeout(120_000) })`.
 */
export function requestTimeout(milliseconds: number): Record<string, string> {
  return { [TIMEOUT_HEADER]: String(milliseconds) };
}

/**
 * Sends the request and gives up after its timeout (the request is cancelled and the call fails with TIMEOUT); the
 * caller's own signal still cancels it at any time (ABORTED).
 */
async function withTimeout(request: Request, send: Fetch): Promise<Response> {
  const milliseconds = Number(request.headers.get(TIMEOUT_HEADER) ?? DEFAULT_REQUEST_TIMEOUT_MS);
  const headers = new Headers(request.headers);
  headers.delete(TIMEOUT_HEADER);
  const controller = new AbortController();
  const outgoing = new Request(request, { headers, signal: controller.signal });
  let timer: ReturnType<typeof setTimeout> | undefined;
  let stopListening = () => undefined as void;
  const givenUp = new Promise<never>((_resolve, reject) => {
    const fail = (name: string) => {
      const reason = new DOMException(name, name);
      controller.abort(reason);
      reject(reason);
    };
    timer = setTimeout(() => fail(TIMEOUT_ERROR), milliseconds);
    const onAbort = () => fail(ABORT_ERROR);
    if (request.signal.aborted) {
      onAbort();
    }
    request.signal.addEventListener('abort', onAbort);
    stopListening = () => request.signal.removeEventListener('abort', onAbort);
  });
  try {
    return await Promise.race([send(outgoing), givenUp]);
  } finally {
    clearTimeout(timer);
    stopListening();
  }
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
 * reachable), TIMEOUT (no answer within {@link DEFAULT_REQUEST_TIMEOUT_MS} or the call's {@link requestTimeout}), ABORTED (cancelled) or UNEXPECTED_RESPONSE (a success without the expected JSON body). Session answers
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

/** A file the server answered: its content as it came and the response (`Content-Disposition`, `Content-Type`). */
export interface TextResult {
  text: string;
  response: Response;
}

/**
 * Like {@link call} for an operation that answers a file of any text type (W25.4 export: properties or JSON): pass
 * `parseAs: 'text'` to the operation, so that the content is passed through unchanged and never parsed. An empty body
 * is an empty file (`''`); an answer that did not come as text (no `parseAs: 'text'`, so the client parsed it) is
 * UNEXPECTED_RESPONSE.
 */
export async function callForText(operation: Promise<Outcome<unknown>>): Promise<TextResult> {
  const { data, response } = await settle(operation, false, false);
  if (typeof data !== 'string') {
    throw ApiError.unexpected(response.status);
  }
  return { text: data, response };
}

/** A binary file the server answered (a PDF): its content and the response. */
export interface FileResult {
  file: Blob;
  response: Response;
}

/**
 * Like {@link callForText} for a binary file (W27.4: the PDF of the labels): pass `parseAs: 'blob'` to the operation. The
 * file has the media type of the answer. JSON or HTML in place of the file (a preview, the page of a proxy) and an empty
 * answer are UNEXPECTED_RESPONSE. Large files: {@link requestTimeout}.
 */
export async function callForFile(operation: Promise<Outcome<unknown>>, mediaType: string): Promise<FileResult> {
  const { data, response } = await settle(operation, false, false);
  if (!(data instanceof Blob) || data.size === 0 || mediaTypeOf(response) !== mediaType) {
    throw ApiError.unexpected(response.status);
  }
  return { file: data, response };
}

/** The media type of an answer without its parameters. */
function mediaTypeOf(response: Response): string | undefined {
  return response.headers.get('Content-Type')?.split(';')[0]?.trim().toLowerCase();
}

/** The If-Match header with the version of an entity (API-C-6): for DELETE, which has no body for `version`. */
export function ifMatch(version: number): Record<string, string> {
  return { [IF_MATCH_HEADER]: `"${version}"` };
}

/** `jsonOnly`: a success must carry JSON (every operation but a file, see {@link callForText} and {@link callForFile}). */
async function settle<T>(operation: Promise<Outcome<T>>, acceptNotModified: boolean, jsonOnly = true):
  Promise<ConditionalResult<T>> {
  const { data, error, response } = await operation;
  if (response === undefined) {
    if (isTimeout(error)) {
      throw ApiError.timeout();
    }
    throw isAbort(error) ? ApiError.aborted() : ApiError.network();
  }
  if (acceptNotModified && response.status === NOT_MODIFIED_STATUS) {
    return { data: undefined, response };
  }
  if (response.ok) {
    // The generated client reports a body it could not parse as error, and returns any other body as it came.
    if (error !== undefined || (jsonOnly && !hasExpectedBody(response))) {
      throw ApiError.unexpected(response.status);
    }
    return { data, response };
  }
  const failure = ApiError.fromResponse(response, error);
  report(failure);
  throw failure;
}

/** Every operation of the contract answers JSON, or nothing (204); files are read with callForText and callForFile. */
function hasExpectedBody(response: Response): boolean {
  return response.status === NO_CONTENT_STATUS || response.headers.get('Content-Length') === '0'
    || JSON_CONTENT_TYPE.test(response.headers.get('Content-Type') ?? '');
}

function isAbort(error: unknown): boolean {
  return typeof error === 'object' && error !== null && (error as { name?: unknown }).name === ABORT_ERROR;
}

function isTimeout(error: unknown): boolean {
  return typeof error === 'object' && error !== null && (error as { name?: unknown }).name === TIMEOUT_ERROR;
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
