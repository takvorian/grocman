import { afterEach, describe, expect, it, vi } from 'vitest';
import { ErrorCode } from '@/api';
import { setUpApp } from '@/test/app';
import { jsonResponse, problemResponse, testUser, withPermissions } from '@/test/fakeServer';
import { appI18n } from '@/shared/i18n';
import { createViewMemory } from '@/shared/list/viewMemory';
import { SIGN_OUT_SAVE_WAIT_MS } from './session';

describe('session store (W01, Q-SEC-7)', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('restores the session of an earlier visit once, with the user language', async () => {
    const { session, server, language } = setUpApp({ user: testUser({ language: 'de' }) });
    await session.restore();
    await session.restore();
    expect(session.signedIn).toBe(true);
    expect(language.current).toBe('de');
    expect(server.requestsTo('GET', '/api/v1/me')).toHaveLength(1);
  });

  it('a failed restore is tried again', async () => {
    const { session, server } = setUpApp();
    server.on('GET', '/api/v1/me', () => problemResponse(500, 'INTERNAL_ERROR', 'Broken.'));
    await expect(session.restore()).rejects.toMatchObject({ status: 500 });
    server.on('GET', '/api/v1/me', () => problemResponse(401, 'UNAUTHENTICATED', 'Sign in.'));
    await session.restore();
    expect(session.signedIn).toBe(false);
  });

  it('Q-SEC-7: permissions decide what the user interface offers', async () => {
    const { session, server } = setUpApp({ user: withPermissions('STOCK_READ') });
    expect(session.holdsAny([])).toBe(false);
    await session.restore();
    expect(session.holdsAny([])).toBe(true);
    expect(session.holdsAny(['STOCK_READ', 'USER_ADMIN'])).toBe(true);
    expect(session.holdsAny(['USER_ADMIN'])).toBe(false);
    expect(server.user).not.toBeNull();
  });

  it('W01.1: signs in with "stay signed in" and adopts the user language; signs out', async () => {
    const { session, server, language } = setUpApp();
    await session.restore();
    server.on('POST', '/api/v1/auth/login', async (request) => {
      server.user = testUser({ language: 'de' });
      expect(await request.json()).toEqual({ username: 'alex', password: 'secret', rememberMe: true });
      return jsonResponse(server.user);
    });
    await session.signIn({ username: 'alex', password: 'secret', rememberMe: true });
    expect(session.user?.username).toBe('alex');
    expect(language.current).toBe('de');
    expect(appI18n.global.t('web.nav.stock')).toBe('Bestand');

    await session.signOut();
    expect(session.signedIn).toBe(false);
    expect(appI18n.global.t('web.nav.stock')).toBe('web.nav.stock');
  });

  it('Q-UX-2: signing out waits for a hanging view save at most SIGN_OUT_SAVE_WAIT_MS, then signs out', async () => {
    const { session, server } = setUpApp({ user: testUser() });
    await session.restore();
    server.on('PUT', '/api/v1/me/views/test.hanging', () => new Promise<Response>(() => undefined));
    createViewMemory('test.hanging', { delayMs: 60_000, onFailure: vi.fn() }).save({ size: 50 });
    vi.useFakeTimers();
    const signedOut = session.signOut();
    await vi.advanceTimersByTimeAsync(SIGN_OUT_SAVE_WAIT_MS - 1);
    expect(server.requestsTo('PUT', '/api/v1/me/views/test.hanging')).toHaveLength(1);
    expect(server.requestsTo('POST', '/api/v1/auth/logout')).toHaveLength(0);
    await vi.advanceTimersByTimeAsync(1);
    await signedOut;
    expect(server.requestsTo('POST', '/api/v1/auth/logout')).toHaveLength(1);
    expect(session.signedIn).toBe(false);
  });

  it('signs out locally even when the server call fails', async () => {
    const { session, server } = setUpApp({ user: testUser() });
    await session.restore();
    server.on('POST', '/api/v1/auth/logout', () => problemResponse(500, 'INTERNAL_ERROR', 'Broken.'));
    await expect(session.signOut()).rejects.toMatchObject({ status: 500 });
    expect(session.signedIn).toBe(false);
    await session.expire();
  });

  it('W01.3: the password change clears the pending change', async () => {
    const { session, server } = setUpApp({ user: testUser({ mustChangePassword: true }) });
    await session.restore();
    expect(session.mustChangePassword).toBe(true);
    server.on('PUT', '/api/v1/me/password', () => {
      server.user = testUser();
      return new Response(null, { status: 204 });
    });
    await session.changePassword('old', 'new-password');
    expect(session.mustChangePassword).toBe(false);
  });

  it('W00.3: the chosen language is stored at the user with the version', async () => {
    const { session, server } = setUpApp({ user: testUser({ version: 3, language: 'en' }) });
    await session.restore();
    server.on('PATCH', '/api/v1/me', async (request) => {
      const body = (await request.json()) as { language: string; version: number };
      server.user = testUser({ version: body.version + 1, language: body.language });
      return jsonResponse(server.user);
    });
    await session.chooseLanguage('de');
    expect(session.user).toMatchObject({ language: 'de', version: 4 });
    const [patch] = server.requestsTo('PATCH', '/api/v1/me');
    expect(await patch?.json()).toEqual({ language: 'de', version: 3 });

    await session.chooseLanguage('de');
    expect(server.requestsTo('PATCH', '/api/v1/me')).toHaveLength(1);
  });

  it('W00.3: after a concurrent change of the user, the language is saved on the latest version', async () => {
    const { session, server } = setUpApp({ user: testUser({ version: 3 }) });
    await session.restore();
    server.user = testUser({ version: 5 });
    server.on('PATCH', '/api/v1/me', async (request) => {
      const body = (await request.json()) as { language: string; version: number };
      if (body.version !== server.user?.version) {
        return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.');
      }
      return jsonResponse(testUser({ version: 6, language: body.language }));
    });
    await session.chooseLanguage('de');
    expect(session.user).toMatchObject({ version: 6, language: 'de' });
  });

  it('other errors when saving the language are passed on', async () => {
    const { session, server } = setUpApp({ user: testUser() });
    await session.restore();
    server.on('PATCH', '/api/v1/me', () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid.'));
    await expect(session.chooseLanguage('de')).rejects.toMatchObject({ code: ErrorCode.VALIDATION_FAILED });
  });
});
