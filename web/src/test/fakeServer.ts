import type { LanguageResponse, MeResponse, Permission, SettingResponse, ViewStateResponse } from '@/api';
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

/**
 * The request as tests read it later: a clone, so that its body can still be read after the handler read the
 * original's, but with the `signal` of the request the client sent, which it keeps alive. In Node a request follows
 * the abort of the signal it was made with (and a clone its parent's) only through a weak reference to its own abort
 * controller: once nothing holds the sent request, a garbage collection between recording and aborting leaves the
 * recorded `signal.aborted` at `false` although the application aborted.
 */
function recorded(request: Request): Request {
  return Object.defineProperty(request.clone(), 'signal', { get: () => request.signal });
}

export function noContent(): Response {
  return new Response(null, { status: 204 });
}

export const LANGUAGES: LanguageResponse[] = [
  { code: 'de', name: 'Deutsch', active: true, defaultLanguage: false, shipped: true },
  { code: 'en', name: 'English', active: true, defaultLanguage: true, shipped: true },
];

export function testUser(overrides: Partial<MeResponse> = {}): MeResponse {
  return {
    id: 1, version: 0, username: 'alex', displayName: 'Alex Example', roles: [], permissions: [],
    mustChangePassword: false, colorScheme: 'SYSTEM', ...overrides,
  };
}

export function withPermissions(...permissions: Permission[]): MeResponse {
  return testUser({ permissions });
}

/** A stored view (`/me/views/{viewKey}`): content and version, like the server's row. */
export interface StoredView {
  content: Record<string, unknown>;
  version: number;
}

/** What the server suggests for a time zone and a currency (`allowedValues`; it accepts others too). */
const SUGGESTIONS: Record<string, string[]> = {
  'general.timeZone': ['America/New_York', 'Asia/Tokyo', 'Europe/Berlin', 'UTC'],
  'general.currency': ['CHF', 'EUR', 'GBP', 'USD'],
};

/** The global settings every signed-in user reads (backend GeneralSettings), with the backend's defaults. */
export function installationSettings(overrides: Partial<Record<string, unknown>> = {}): SettingResponse[] {
  const values: Record<string, unknown> = {
    'general.timeZone': 'Europe/Berlin', 'general.currency': 'EUR', 'general.weekStart': 'SATURDAY',
    'general.colorScheme': 'SYSTEM', ...overrides,
  };
  const types: Record<string, SettingResponse['type']> = {
    'general.timeZone': 'TIME_ZONE', 'general.currency': 'CURRENCY', 'general.weekStart': 'ENUM',
    'general.colorScheme': 'ENUM',
  };
  return Object.entries(values).map(([key, value]) => ({
    key, value: value as SettingResponse['value'], type: types[key] ?? 'TEXT', secret: false, stored: false,
    changeable: false, ...(SUGGESTIONS[key] === undefined ? {} : { allowedValues: SUGGESTIONS[key] }),
  }));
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
  /** `general.*` settings of the installation (GET /settings). */
  settings: SettingResponse[] = installationSettings();
  /** Settings that need another permission than the signed-in administrator's (`changeable: false`). */
  readonly lockedSettings = new Set<string>();
  /** The user's colour scheme (`user.colorScheme`): value `null` and no version = never chosen. */
  userColorScheme: { value: string | null; version?: number } = { value: null };
  /** Texts of test-only features, delivered with the shipped ones when signed in. */
  extraTexts: Partial<Record<ShippedLanguage, Record<string, string>>> = {};
  /** Remembered list views of the user (`/me/views/{viewKey}`). */
  readonly views = new Map<string, StoredView>();
  private readonly routes: Route[] = [];
  private readonly entityTags = new Map<string, string>();

  constructor() {
    this.installDefaults();
  }

  readonly fetch = async (request: Request): Promise<Response> => {
    this.requests.push(recorded(request));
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

  /** The answer a request gets now (before a later `on` replaces it), to wrap it: `const original = …`. */
  handlerFor(method: string, path: string): (request: Request) => Response | Promise<Response> {
    const routes = [...this.routes].reverse();
    return (request) => {
      for (const route of routes) {
        const match = route.pattern.exec(path);
        if (route.method === method && match !== null) {
          return route.handler(request, match);
        }
      }
      return problemResponse(404, 'NOT_FOUND', 'Not found');
    };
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
    this.on('GET', '/api/v1/settings', () => jsonResponse(this.settingsForCaller()));
    this.on('GET', '/api/v1/me/settings', () => jsonResponse(this.userSettings()));
    this.on('PUT', '/api/v1/me/settings', (request) => this.changeUserSettings(request));
    this.on('GET', /^\/api\/v1\/me\/views\/([^/]+)$/, (_request, match) => this.view(match[1] as string));
    this.on('PUT', /^\/api\/v1\/me\/views\/([^/]+)$/, (request, match) => this.putView(request, match[1] as string));
    this.on('POST', '/api/v1/auth/logout', (request) => {
      if (!this.csrfValid(request)) {
        return problemResponse(403, 'CSRF_TOKEN_INVALID', 'Invalid CSRF token.');
      }
      this.user = null;
      this.issueCsrfCookie('token-after-logout');
      return noContent();
    });
  }

  /**
   * The global settings as the signed-in user gets them: changeable with SETTINGS_ADMIN (M1-B0 (9)); those of the
   * notifications only administrators read (NotificationSettings: none is `readableByAll`).
   */
  settingsForCaller(): SettingResponse[] {
    const administrator = this.user?.permissions.includes('SETTINGS_ADMIN') ?? false;
    const readable = this.settings.filter(({ key }) => administrator || !key.startsWith('notifications.'));
    return readable.map((setting) => ({ ...setting,
      changeable: administrator && !this.lockedSettings.has(setting.key) }));
  }

  private userSettings(): SettingResponse[] {
    // a value never chosen (or reset) is absent, never null
    const { value, version } = this.userColorScheme;
    return [{ key: 'user.colorScheme', type: 'ENUM', secret: false, stored: false, changeable: true,
      ...(value === null ? {} : { value }), ...(version === undefined ? {} : { version }) }];
  }

  private async changeUserSettings(request: Request): Promise<Response> {
    const body = await request.json() as { settings: { key: string; value: string | null; version?: number }[] };
    const [change] = body.settings;
    if (change?.version !== this.userColorScheme.version) {
      return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.', { errors: [
        { field: 'settings[0].version', code: 'CONCURRENT_MODIFICATION', message: 'Changed meanwhile.' }] });
    }
    this.userColorScheme = { value: change?.value ?? null, version: (this.userColorScheme.version ?? -1) + 1 };
    return jsonResponse(this.userSettings());
  }

  private view(viewKey: string): Response {
    const view = this.views.get(viewKey);
    // nothing stored: 200 with only the key (the server's contract)
    return jsonResponse((view === undefined ? { viewKey } : { viewKey, ...view }) satisfies ViewStateResponse);
  }

  private async putView(request: Request, viewKey: string): Promise<Response> {
    const body = await request.json() as { content: Record<string, unknown>; version?: number };
    const stored = this.views.get(viewKey);
    if (body.version !== stored?.version) {
      return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.');
    }
    this.views.set(viewKey, { content: body.content, version: (stored?.version ?? -1) + 1 });
    return this.view(viewKey);
  }

  private texts(request: Request, language: ShippedLanguage): Response {
    const signedIn = this.user !== null;
    const texts = { ...deliveredTexts(language, signedIn), ...(signedIn ? this.extraTexts[language] : {}) };
    const cacheKey = `${language}|${signedIn}`;
    const entityTag = this.entityTags.get(cacheKey) ?? `"${language}-${signedIn}-1"`;
    this.entityTags.set(cacheKey, entityTag);
    if (request.headers.get('If-None-Match') === entityTag) {
      return new Response(null, { status: 304, headers: { ETag: entityTag } });
    }
    return jsonResponse(texts, { headers: { ETag: entityTag } });
  }
}
