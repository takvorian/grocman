import { beforeEach, describe, expect, it, vi } from 'vitest';
import { clearCookies } from '@/test/app';
import { jsonResponse, problemResponse, TEST_ORIGIN } from '@/test/fakeServer';
import { CSRF_HEADER } from './csrf';
import { createTransport, CSRF_TOKEN_SOURCE } from './transport';

const settings = { language: () => 'de', origin: TEST_ORIGIN };

function post(): Request {
  return new Request(`${TEST_ORIGIN}/api/v1/me/password`, { method: 'POST', body: JSON.stringify({ a: 1 }) });
}

function csrfRejection(): Response {
  return problemResponse(403, 'CSRF_TOKEN_INVALID', 'Invalid token.');
}

describe('transport (Q-SEC-2, API-C-5)', () => {
  beforeEach(() => {
    clearCookies();
  });

  it('sends Accept-Language and the CSRF header from the cookie on state-changing requests only', async () => {
    document.cookie = 'XSRF-TOKEN=t1; path=/';
    const send = vi.fn((request: Request) => Promise.resolve(jsonResponse({ seen: request.headers.get(CSRF_HEADER) })));
    const transport = createTransport(settings, send);

    await transport(post());
    await transport(new Request(`${TEST_ORIGIN}/api/v1/me`));

    const [sentPost, sentGet] = send.mock.calls.map(([request]) => request);
    expect(sentPost?.headers.get(CSRF_HEADER)).toBe('t1');
    expect(sentPost?.headers.get('Accept-Language')).toBe('de');
    expect(sentPost?.credentials).toBe('same-origin');
    expect(sentGet?.headers.get(CSRF_HEADER)).toBeNull();
    expect(sentGet?.headers.get('Accept-Language')).toBe('de');
  });

  it('omits Accept-Language while no language is known and the CSRF header without cookie', async () => {
    const send = vi.fn(() => Promise.resolve(jsonResponse({})));
    await createTransport({ language: () => undefined, origin: TEST_ORIGIN }, send)(post());
    const [sent] = send.mock.calls[0] as unknown as [Request];
    expect(sent.headers.get('Accept-Language')).toBeNull();
    expect(sent.headers.get(CSRF_HEADER)).toBeNull();
  });

  it('retries once with the new cookie the 403 CSRF_TOKEN_INVALID answer brought, body included', async () => {
    document.cookie = 'XSRF-TOKEN=stale; path=/';
    const bodies: string[] = [];
    const send = vi.fn(async (request: Request) => {
      bodies.push(await request.clone().text());
      if (request.headers.get(CSRF_HEADER) === 'stale') {
        document.cookie = 'XSRF-TOKEN=fresh; path=/'; // Set-Cookie of the rejection
        return csrfRejection();
      }
      return jsonResponse({ ok: true });
    });

    const response = await createTransport(settings, send)(post());

    expect(response.status).toBe(200);
    expect(send).toHaveBeenCalledTimes(2);
    expect((send.mock.calls[1] as unknown as [Request])[0].headers.get(CSRF_HEADER)).toBe('fresh');
    expect(bodies).toEqual(['{"a":1}', '{"a":1}']);
  });

  it('without a new cookie, fetches one with a public GET before the single retry', async () => {
    const send = vi.fn((request: Request) => {
      if (request.url.endsWith(CSRF_TOKEN_SOURCE)) {
        document.cookie = 'XSRF-TOKEN=issued; path=/'; // CsrfCookieFilter issues the missing cookie
        return Promise.resolve(jsonResponse({ content: [] }));
      }
      return Promise.resolve(request.headers.get(CSRF_HEADER) === 'issued' ? jsonResponse({}) : csrfRejection());
    });

    const response = await createTransport(settings, send)(post());

    expect(response.status).toBe(200);
    expect(send.mock.calls.map(([request]) => `${request.method} ${new URL(request.url).pathname}`)).toEqual([
      'POST /api/v1/me/password', 'GET /api/v1/i18n/languages', 'POST /api/v1/me/password']);
  });

  it('retries only once and never for other 403 answers or safe requests', async () => {
    const rejectAlways = vi.fn<(request: Request) => Promise<Response>>(() => Promise.resolve(csrfRejection()));
    expect((await createTransport(settings, rejectAlways)(post())).status).toBe(403);
    expect(rejectAlways.mock.calls.filter(([request]) => request.method === 'POST')).toHaveLength(2);

    const forbidden = vi.fn(() => Promise.resolve(problemResponse(403, 'FORBIDDEN', 'No.')));
    await createTransport(settings, forbidden)(post());
    expect(forbidden).toHaveBeenCalledTimes(1);

    const notJson = vi.fn(() => Promise.resolve(new Response('denied', { status: 403 })));
    await createTransport(settings, notJson)(post());
    expect(notJson).toHaveBeenCalledTimes(1);

    const safe = vi.fn(() => Promise.resolve(csrfRejection()));
    await createTransport(settings, safe)(new Request(`${TEST_ORIGIN}/api/v1/me`));
    expect(safe).toHaveBeenCalledTimes(1);
  });
});
