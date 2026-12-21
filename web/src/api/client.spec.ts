import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearCookies } from '@/test/app';
import { FakeServer, jsonResponse, problemResponse, TEST_ORIGIN, testUser } from '@/test/fakeServer';
import {
  api, call, callConditional, callForText, configureApi, DEFAULT_REQUEST_TIMEOUT_MS, ErrorCode, ifMatch, isApiError, requestTimeout,
  type ApiEvents,
} from './index';

describe('API wrapper (API-C-5, Q-SEC-2)', () => {
  let server: FakeServer;
  let events: ApiEvents;

  beforeEach(() => {
    clearCookies();
    server = new FakeServer();
    server.issueCsrfCookie();
    events = { onUnauthenticated: vi.fn(), onPasswordChangeRequired: vi.fn() };
    configureApi({ language: () => 'de', events, fetch: server.fetch, origin: TEST_ORIGIN });
  });

  it('returns the data of a successful call, sent below /api/v1 with Accept-Language', async () => {
    server.user = testUser({ displayName: 'Alex' });
    const me = await call(api.me());
    expect(me.displayName).toBe('Alex');
    const [request] = server.requestsTo('GET', '/api/v1/me');
    expect(request?.url).toBe(`${TEST_ORIGIN}/api/v1/me`);
    expect(request?.headers.get('Accept-Language')).toBe('de');
  });

  it('API-C-6: passes the version of the entity through, in the body or as If-Match', async () => {
    server.user = testUser({ version: 7 });
    server.on('PATCH', '/api/v1/me', async (request) => jsonResponse({ ...testUser(), ...(await request.json()) }));
    await call(api.updateProfile({ body: { language: 'de', version: 7 } }));
    const [patch] = server.requestsTo('PATCH', '/api/v1/me');
    expect(await patch?.json()).toEqual({ language: 'de', version: 7 });
    expect(patch?.headers.get('X-XSRF-TOKEN')).toBe(server.csrfToken);
    expect(ifMatch(7)).toEqual({ 'If-Match': '"7"' });
  });

  it('throws ApiError with code, detail, field errors and Retry-After', async () => {
    server.on('POST', '/api/v1/auth/login', () => problemResponse(429, 'LOGIN_LOCKED', 'Gesperrt.',
      { headers: { 'Retry-After': '240' } }));
    const error: unknown = await call(api.login({ body: { username: 'a', password: 'b' } })).catch((e: unknown) => e);
    expect(isApiError(error, ErrorCode.LOGIN_LOCKED)).toBe(true);
    expect(error).toMatchObject({ status: 429, detail: 'Gesperrt.', retryAfterSeconds: 240 });
    expect(events.onUnauthenticated).not.toHaveBeenCalled();
  });

  it('a network failure becomes ApiError NETWORK', async () => {
    configureApi({ language: () => 'en', events, fetch: () => Promise.reject(new TypeError('offline')),
      origin: TEST_ORIGIN });
    await expect(call(api.me())).rejects.toMatchObject({ code: ErrorCode.NETWORK, status: 0 });
  });

  it('H6: an aborted request is its own kind (ABORTED), not a lost connection', async () => {
    configureApi({ language: () => 'en', events, origin: TEST_ORIGIN,
      fetch: () => Promise.reject(new DOMException('The operation was aborted.', 'AbortError')) });
    await expect(call(api.me())).rejects.toMatchObject({ code: ErrorCode.ABORTED, status: 0 });
  });

  it.each([
    ['an HTML page', () => new Response('<html>proxy</html>', { status: 200, headers: { 'Content-Type': 'text/html' } })],
    ['broken JSON', () => new Response('{"id":', { status: 200, headers: { 'Content-Type': 'application/json' } })],
    ['no content type', () => new Response('plain', { status: 200 })],
  ])('H6: a 2xx answer that is not the expected JSON (%s) is UNEXPECTED_RESPONSE, never undefined', async (_case,
    answer) => {
    server.on('GET', '/api/v1/me', answer);
    await expect(call(api.me())).rejects.toMatchObject({ code: ErrorCode.UNEXPECTED_RESPONSE, status: 200 });
  });

  it('W25.4: a file answer (text or JSON) is passed through unparsed with its response; failures stay ApiError',
    async () => {
      const properties = 'web.a=x\\u00e9\nweb.b={0} | @:c\n';
      server.on('GET', '/api/v1/i18n/texts/export', (request) => (new URL(request.url).searchParams.get('format')
        === 'json' ? new Response('{\n  "web.a" : "x"\n}', { headers: { 'Content-Type': 'application/json' } })
        : new Response(properties, { headers: { 'Content-Type': 'text/plain;charset=UTF-8',
          'Content-Disposition': 'attachment; filename="texts_de.properties"' } })));
      const text = await callForText(api.exportTexts({ query: { language: 'de', format: 'properties' }, parseAs: 'text' }));
      expect(text.text).toBe(properties);
      expect(text.response.headers.get('Content-Disposition')).toContain('texts_de.properties');
      const json = await callForText(api.exportTexts({ query: { language: 'de', format: 'json' }, parseAs: 'text' }));
      expect(json.text).toBe('{\n  "web.a" : "x"\n}');
      // without parseAs the JSON would be parsed: not a file any more
      await expect(callForText(api.exportTexts({ query: { language: 'de', format: 'json' } })))
        .rejects.toMatchObject({ code: ErrorCode.UNEXPECTED_RESPONSE });
      // an empty body is an empty file
      server.on('GET', '/api/v1/i18n/texts/export', () => new Response('',
        { headers: { 'Content-Type': 'text/plain;charset=UTF-8' } }));
      expect((await callForText(api.exportTexts({ query: { language: 'de', format: 'properties' }, parseAs: 'text' })))
        .text).toBe('');
      server.on('GET', '/api/v1/i18n/texts/export', () => problemResponse(404, 'LANGUAGE_NOT_FOUND', 'Unknown.'));
      await expect(callForText(api.exportTexts({ query: { language: 'xx', format: 'json' }, parseAs: 'text' })))
        .rejects.toMatchObject({ code: 'LANGUAGE_NOT_FOUND', detail: 'Unknown.' });
    });

  it('H6: 204 and problem+json-like JSON types are accepted as they are', async () => {
    server.on('POST', '/api/v1/auth/logout', () => new Response(null, { status: 204 }));
    await expect(call(api.logout())).resolves.toBeDefined();
    server.user = testUser();
    server.on('GET', '/api/v1/me', () => new Response(JSON.stringify(testUser()),
      { headers: { 'Content-Type': 'application/vnd.grocman+json; charset=utf-8' } }));
    await expect(call(api.me())).resolves.toMatchObject({ username: 'alex' });
  });

  it('H6: a 401 without problem body still means "session expired"', async () => {
    server.on('GET', '/api/v1/me', () => new Response('<html>401</html>', { status: 401,
      headers: { 'Content-Type': 'text/html' } }));
    await expect(call(api.me())).rejects.toMatchObject({ status: 401, code: ErrorCode.UNEXPECTED_RESPONSE });
    expect(events.onUnauthenticated).toHaveBeenCalledTimes(1);
  });

  it('401 UNAUTHENTICATED is reported to the session (expired session), 401 INVALID_CREDENTIALS is not', async () => {
    await expect(call(api.me())).rejects.toMatchObject({ code: ErrorCode.UNAUTHENTICATED });
    expect(events.onUnauthenticated).toHaveBeenCalledTimes(1);

    server.on('POST', '/api/v1/auth/login', () => problemResponse(401, 'INVALID_CREDENTIALS', 'Wrong.'));
    await expect(call(api.login({ body: { username: 'a', password: 'b' } }))).rejects.toBeDefined();
    expect(events.onUnauthenticated).toHaveBeenCalledTimes(1);
  });

  it('W01.3: 403 PASSWORD_CHANGE_REQUIRED is reported; other 403 are not', async () => {
    server.on('GET', '/api/v1/system/info', () => problemResponse(403, 'PASSWORD_CHANGE_REQUIRED', 'Change it.'));
    await expect(call(api.getSystemInfo())).rejects.toMatchObject({ code: ErrorCode.PASSWORD_CHANGE_REQUIRED });
    expect(events.onPasswordChangeRequired).toHaveBeenCalledTimes(1);

    server.on('GET', '/api/v1/system/info', () => problemResponse(403, 'FORBIDDEN', 'No.'));
    await expect(call(api.getSystemInfo())).rejects.toMatchObject({ code: ErrorCode.FORBIDDEN });
    expect(events.onPasswordChangeRequired).toHaveBeenCalledTimes(1);
  });

  it('Q-SEC-2: a rejected CSRF token is renewed and the request repeated once', async () => {
    server.user = testUser();
    document.cookie = 'XSRF-TOKEN=outdated; path=/';
    server.on('POST', '/api/v1/auth/logout', (request) => {
      if (request.headers.get('X-XSRF-TOKEN') !== server.csrfToken) {
        server.issueCsrfCookie(server.csrfToken); // the 403 carries the valid cookie again
        return problemResponse(403, 'CSRF_TOKEN_INVALID', 'Invalid.');
      }
      return new Response(null, { status: 204 });
    });
    await call(api.logout());
    expect(server.requestsTo('POST', '/api/v1/auth/logout').map((r) => r.headers.get('X-XSRF-TOKEN')))
      .toEqual(['outdated', server.csrfToken]);
  });

  it('Q-I18N-3: a conditional request answered 304 has no data and is no error', async () => {
    const first = await callConditional(api.texts({ path: { locale: 'en' }, query: { scope: 'web' } }));
    const entityTag = first.response.headers.get('ETag') ?? '';
    const second = await callConditional(api.texts({ path: { locale: 'en' }, query: { scope: 'web' },
      headers: { 'If-None-Match': entityTag } }));
    expect(first.data?.['web.login.submit']).toBe('Sign in');
    expect(second.response.status).toBe(304);
    expect(second.data).toBeUndefined();
    await expect(call(api.texts({ path: { locale: 'en' }, query: { scope: 'web' },
      headers: { 'If-None-Match': entityTag } }))).rejects.toMatchObject({ status: 304 });
  });

  describe('request timeout', () => {
    afterEach(() => {
      vi.useRealTimers();
    });

    /** A server that never answers this path. */
    function hang(path: string): void {
      server.on('GET', path, () => new Promise<Response>(() => undefined));
    }

    it('a request without answer fails with TIMEOUT after the default timeout', async () => {
      vi.useFakeTimers();
      server.user = testUser();
      hang('/api/v1/me');
      const result = call(api.me()).catch((error: unknown) => error);
      await vi.advanceTimersByTimeAsync(DEFAULT_REQUEST_TIMEOUT_MS - 1);
      let settled = false;
      void result.then(() => {
        settled = true;
      });
      await vi.advanceTimersByTimeAsync(0);
      expect(settled).toBe(false);
      await vi.advanceTimersByTimeAsync(1);
      expect(isApiError(await result, ErrorCode.TIMEOUT)).toBe(true);
    });

    it('a call may set its own timeout; the marker header never reaches the server', async () => {
      vi.useFakeTimers();
      server.user = testUser();
      hang('/api/v1/me');
      const long = DEFAULT_REQUEST_TIMEOUT_MS * 2;
      let outcome: unknown;
      void call(api.me({ headers: requestTimeout(long) })).catch((error: unknown) => {
        outcome = error;
      });
      await vi.advanceTimersByTimeAsync(DEFAULT_REQUEST_TIMEOUT_MS);
      expect(outcome).toBeUndefined();
      await vi.advanceTimersByTimeAsync(long - DEFAULT_REQUEST_TIMEOUT_MS);
      expect(isApiError(outcome, ErrorCode.TIMEOUT)).toBe(true);
      const [request] = server.requestsTo('GET', '/api/v1/me');
      expect([...(request?.headers.keys() ?? [])].filter((name) => name.startsWith('x-grocman'))).toEqual([]);
    });

    it('the caller\'s own signal still cancels a hanging request (ABORTED), and a quick answer clears the timer',
      async () => {
        vi.useFakeTimers();
        server.user = testUser();
        hang('/api/v1/me');
        const controller = new AbortController();
        const result = call(api.me({ signal: controller.signal })).catch((error: unknown) => error);
        await vi.advanceTimersByTimeAsync(10);
        controller.abort();
        expect(isApiError(await result, ErrorCode.ABORTED)).toBe(true);
        server.on('GET', '/api/v1/me', () => jsonResponse(testUser()));
        await call(api.me());
        expect(vi.getTimerCount()).toBe(0);
      });
  });
});
