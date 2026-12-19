import type { LanguageResponse, MeResponse, Permission } from '@/api';
import { CSRF_COOKIE, CSRF_HEADER } from '@/api/csrf';
import { deliveredTexts, type ShippedLanguage } from './shippedTexts';

type Handler = (request: Request, match: RegExpExecArray) => Response | Promise<Response>;

interface Route {
  method: string;
  pattern: RegExp;
  handler: Handler;
}

export const TEST_ORIGIN = 'http://localhost:3000';

export function jsonResponse(body: unknown, init: ResponseInit = {}): Response {
  const headers = new Headers(init.headers);
  headers.set('Content-Type', 'application/json');
  return new Response(JSON.stringify(body), { ...init, headers });
}

export function problemResponse(status: number, code: string, detail: string,
  extra: { errors?: { field: string; code: string; message: string }[]; headers?: HeadersInit } = {}): Response {
  return jsonResponse({ type: 'about:blank', status, code, detail, instance: '/test', errors: extra.errors },
    { status, headers: { ...extra.headers, 'Content-Type': 'application/problem+json' } });
}

export function noContent(): Response {
  return new Response(null, { status: 204 });
}

export const LANGUAGES: LanguageResponse[] = [
  { code: 'de', name: 'Deutsch', active: true, defaultLanguage: false },
  { code: 'en', name: 'English', active: true, defaultLanguage: true },
];

export function testUser(overrides: Partial<MeResponse> = {}): MeResponse {
  return {
    id: 1, version: 0, username: 'alex', displayName: 'Alex Example', roles: [], permissions: [],
    mustChangePassword: false, ...overrides,
  };
}

export function withPermissions(...permissions: Permission[]): MeResponse {
  return testUser({ permissions });
}

/**
 * A stand-in for the backend in component and store tests: the real API wrapper and transport run against it. It
 * keeps a session (signed-in user) and the CSRF cookie like the server, and records every request.
 */
export class FakeServer {
  readonly requests: Request[] = [];
  user: MeResponse | null = null;
  /** Value of the CSRF cookie the server expects in the header. */
  csrfToken = 'token-1';
  private readonly routes: Route[] = [];
  private readonly entityTags = new Map<string, string>();

  constructor() {
    this.installDefaults();
  }

  readonly fetch = async (request: Request): Promise<Response> => {
    this.requests.push(request.clone());
    const url = new URL(request.url);
    for (const route of [...this.routes].reverse()) {
      const match = route.pattern.exec(url.pathname);
      if (route.method === request.method && match !== null) {
        return route.handler(request, match);
      }
    }
    return problemResponse(404, 'NOT_FOUND', 'Not found');
  };

  on(method: string, path: string | RegExp, handler: Handler): this {
    const pattern = typeof path === 'string' ? new RegExp(`^${path.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}$`) : path;
    this.routes.push({ method, pattern, handler });
    return this;
  }

  /** Requests to a path, in order. */
  requestsTo(method: string, path: string): Request[] {
    return this.requests.filter((request) => request.method === method && new URL(request.url).pathname === path);
  }

  /** Sets the CSRF cookie in the (jsdom) browser as a server response would. */
  issueCsrfCookie(token = this.csrfToken): void {
    this.csrfToken = token;
    document.cookie = `${CSRF_COOKIE}=${token}; path=/`;
  }

  private csrfValid(request: Request): boolean {
    return request.headers.get(CSRF_HEADER) === this.csrfToken;
  }

  private installDefaults(): void {
    this.on('GET', '/api/v1/me', () => (this.user === null
      ? problemResponse(401, 'UNAUTHENTICATED', 'Please sign in.')
      : jsonResponse(this.user)));
    this.on('GET', '/api/v1/i18n/languages', () => jsonResponse({
      content: LANGUAGES, page: 0, size: LANGUAGES.length, totalElements: LANGUAGES.length,
    }));
    this.on('GET', /^\/api\/v1\/i18n\/([a-z]{2})$/, (request, match) => this.texts(request, match[1] as ShippedLanguage));
    this.on('POST', '/api/v1/auth/logout', (request) => {
      if (!this.csrfValid(request)) {
        return problemResponse(403, 'CSRF_TOKEN_INVALID', 'Invalid CSRF token.');
      }
      this.user = null;
      this.issueCsrfCookie('token-after-logout');
      return noContent();
    });
  }

  private texts(request: Request, language: ShippedLanguage): Response {
    const signedIn = this.user !== null;
    const texts = deliveredTexts(language, signedIn);
    const cacheKey = `${language}|${signedIn}`;
    const entityTag = this.entityTags.get(cacheKey) ?? `"${language}-${signedIn}-1"`;
    this.entityTags.set(cacheKey, entityTag);
    if (request.headers.get('If-None-Match') === entityTag) {
      return new Response(null, { status: 304, headers: { ETag: entityTag } });
    }
    return jsonResponse(texts, { headers: { ETag: entityTag } });
  }
}
