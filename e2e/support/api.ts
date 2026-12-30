import type { APIRequestContext, APIResponse } from '@playwright/test';

const API = '/api/v1';
const CSRF_COOKIE = 'XSRF-TOKEN';
const CSRF_HEADER = 'X-XSRF-TOKEN';
/** Largest page the API delivers. */
const PAGE_SIZE = 500;

type ChangingMethod = 'POST' | 'PUT' | 'PATCH';
type Query = Record<string, string | number | boolean>;

export interface Page<T> {
  content: T[];
  totalElements: number;
}

/**
 * The REST API as fixtures use it: with the web session of its request context and the CSRF header. A refused request
 * fails the test with the answer of the server. Paths start after `/api/v1`.
 */
export class Api {
  constructor(readonly request: APIRequestContext) {}

  async get<T>(path: string, params: Query = {}): Promise<T> {
    return await answer<T>('GET', path, await this.request.get(API + path, { params }));
  }

  /** Every entry of a list endpoint, page by page. */
  async getAll<T>(path: string, params: Query = {}): Promise<T[]> {
    const entries: T[] = [];
    for (let page = 0; ; page++) {
      const { content, totalElements } = await this.get<Page<T>>(path, { ...params, page, size: PAGE_SIZE });
      entries.push(...content);
      if (content.length === 0 || entries.length >= totalElements) {
        return entries;
      }
    }
  }

  async post<T>(path: string, data: unknown, headers: Record<string, string> = {}): Promise<T> {
    return await answer<T>('POST', path, await this.send('POST', path, data, headers));
  }

  async put(path: string, data: unknown): Promise<void> {
    await requireSuccess('PUT', path, await this.send('PUT', path, data));
  }

  async patch(path: string, data: unknown): Promise<void> {
    await requireSuccess('PATCH', path, await this.send('PATCH', path, data));
  }

  /** The bare response of a changing request, for callers that expect a refusal. */
  async send(method: ChangingMethod, path: string, data: unknown, headers: Record<string, string> = {}):
    Promise<APIResponse> {
    return await this.request.fetch(API + path,
      { method, data, headers: { ...headers, [CSRF_HEADER]: await this.csrfToken() } });
  }

  /** The server renews the token at sign-in and sign-out, so it is read before every request. */
  private async csrfToken(): Promise<string> {
    const stored = await this.storedCsrfToken();
    if (stored !== undefined) {
      return stored;
    }
    await this.get('/i18n/languages'); // any answer brings the cookie
    const issued = await this.storedCsrfToken();
    if (issued === undefined) {
      throw new Error(`The server issued no cookie ${CSRF_COOKIE}`);
    }
    return issued;
  }

  private async storedCsrfToken(): Promise<string | undefined> {
    const { cookies } = await this.request.storageState();
    return cookies.find(({ name }) => name === CSRF_COOKIE)?.value;
  }
}

async function requireSuccess(method: string, path: string, response: APIResponse): Promise<void> {
  if (!response.ok()) {
    throw new Error(`${method} ${API}${path} answered ${response.status()}: ${await response.text()}`);
  }
}

async function answer<T>(method: string, path: string, response: APIResponse): Promise<T> {
  await requireSuccess(method, path, response);
  return await response.json() as T;
}
