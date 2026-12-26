import { describe, expect, it, vi } from 'vitest';
import { renderApp, settle } from '@/test/app';
import { routeIs } from '@/test/events';
import { problemResponse, testUser, withPermissions } from '@/test/fakeServer';
import { api, call } from '@/api';

describe('session answers of any request (W01)', () => {
  it('an expired session leads to the sign-in page at the next request, keeping the target', async () => {
    const { router, server, session } = await renderApp('/', { user: testUser() });
    expect(router.currentRoute.value.name).toBe('home');
    server.user = null; // the session expired on the server

    await expect(call(api.me())).rejects.toMatchObject({ code: 'UNAUTHENTICATED' });

    await routeIs(router, (route) => expect(route.name).toBe('login'));
    expect(session.signedIn).toBe(false);
    expect(router.currentRoute.value.query).toEqual({ redirect: '/' });
  });

  it('401 while signed out (sign-in page) changes nothing', async () => {
    const { router } = await renderApp('/login');
    await expect(call(api.me())).rejects.toBeDefined();
    await settle();
    expect(router.currentRoute.value.fullPath).toBe('/login');
  });

  it('W01.3: a password change required meanwhile leads to the password page', async () => {
    const { router, server } = await renderApp('/', { user: withPermissions() });
    server.user = testUser({ mustChangePassword: true });
    server.on('GET', '/api/v1/system/info', () => new Response(JSON.stringify({
      code: 'PASSWORD_CHANGE_REQUIRED', detail: 'Change it.' }), { status: 403 }));

    await expect(call(api.getSystemInfo())).rejects.toBeDefined();

    await routeIs(router, (route) => expect(route.name).toBe('passwordChange'));
    expect(router.currentRoute.value.query).toEqual({ redirect: '/' });
  });

  it('H7: many parallel 401 answers lead to one expiry and one navigation', async () => {
    const { router, server } = await renderApp('/', { user: testUser() });
    server.user = null;
    const push = vi.spyOn(router, 'push');
    const textsBefore = server.requestsTo('GET', '/api/v1/i18n/en').length;

    await Promise.allSettled([call(api.me()), call(api.me()), call(api.me()), call(api.me())]);

    await routeIs(router, (route) => expect(route.name).toBe('login'));
    await settle();
    expect(push).toHaveBeenCalledTimes(1);
    expect(server.requestsTo('GET', '/api/v1/i18n/en').length - textsBefore).toBe(1); // sign-in texts once
  });

  it('H7: many parallel PASSWORD_CHANGE_REQUIRED answers lead to one GET /me and one navigation', async () => {
    const { router, server } = await renderApp('/', { user: withPermissions() });
    server.user = testUser({ mustChangePassword: true });
    server.on('GET', '/api/v1/system/info', () => problemResponse(403, 'PASSWORD_CHANGE_REQUIRED', 'Change it.'));
    const push = vi.spyOn(router, 'push');
    const readsBefore = server.requestsTo('GET', '/api/v1/me').length;

    await Promise.allSettled([1, 2, 3, 4].map(() => call(api.getSystemInfo())));

    await routeIs(router, (route) => expect(route.name).toBe('passwordChange'));
    await settle();
    expect(server.requestsTo('GET', '/api/v1/me').length - readsBefore).toBe(1);
    expect(push).toHaveBeenCalledTimes(1);

    await Promise.allSettled([call(api.getSystemInfo())]);
    await settle();
    expect(server.requestsTo('GET', '/api/v1/me').length - readsBefore).toBe(1); // already on the password page
  });
});
