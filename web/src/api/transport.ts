import { CSRF_HEADER, needsCsrfToken, readCsrfToken } from './csrf';
import { ErrorCode } from './errors';

const ACCEPT_LANGUAGE_HEADER = 'Accept-Language';
const FORBIDDEN_STATUS = 403;
/**
 * A cheap public GET: every response of the session filter chain issues the CSRF cookie when the browser has none
 * (backend CsrfCookieFilter), so this request yields a fresh token.
 */
export const CSRF_TOKEN_SOURCE = '/api/v1/i18n/languages?size=1';

export type Fetch = (request: Request) => Promise<Response>;

export interface TransportSettings {
  /** Language for Accept-Language: server messages come back in it. */
  language(): string | undefined;
  /** Origin the relative API paths are resolved against. */
  origin: string;
}

/**
 * The fetch function of the generated client: same-origin cookies, Accept-Language, the CSRF header on state-changing
 * requests and one automatic retry after 403 CSRF_TOKEN_INVALID with a fresh token (Q-SEC-2).
 */
export function createTransport(settings: TransportSettings, send: Fetch): Fetch {
  const prepare = (request: Request, csrfToken: string | undefined): Request => {
    const headers = new Headers(request.headers);
    const language = settings.language();
    if (language !== undefined) {
      headers.set(ACCEPT_LANGUAGE_HEADER, language);
    }
    if (csrfToken !== undefined && needsCsrfToken(request.method)) {
      headers.set(CSRF_HEADER, csrfToken);
    }
    return new Request(request, { headers, credentials: 'same-origin' });
  };

  /**
   * The token after a rejection: the 403 usually carries a new cookie (the server creates one when the browser had
   * none); otherwise one public GET makes the server issue it.
   */
  const freshCsrfToken = async (rejected: string | undefined): Promise<string | undefined> => {
    const current = readCsrfToken();
    if (current !== undefined && current !== rejected) {
      return current;
    }
    await send(new Request(new URL(CSRF_TOKEN_SOURCE, settings.origin), { credentials: 'same-origin' }));
    return readCsrfToken();
  };

  return async (request: Request): Promise<Response> => {
    const retry = needsCsrfToken(request.method) ? request.clone() : undefined;
    const sentToken = readCsrfToken();
    const response = await send(prepare(request, sentToken));
    if (retry === undefined || !(await isCsrfRejection(response))) {
      return response;
    }
    return send(prepare(retry, await freshCsrfToken(sentToken)));
  };
}

async function isCsrfRejection(response: Response): Promise<boolean> {
  if (response.status !== FORBIDDEN_STATUS) {
    return false;
  }
  try {
    const body = (await response.clone().json()) as { code?: unknown };
    return body.code === ErrorCode.CSRF_TOKEN_INVALID;
  } catch {
    return false;
  }
}
