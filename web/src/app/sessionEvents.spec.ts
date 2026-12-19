import { describe, expect, it, vi } from 'vitest';
import { renderApp, settle } from '@/test/app';
import { testUser, withPermissions } from '@/test/fakeServer';
import { api, call } from '@/api';

describe('session answers of any request (W01)', () => {
  it('an expired session leads to the sign-in page at the next request, keeping the target', async () => {
    const { router, server, session } = await renderApp('/', { user: testUser() });
    expect(router.currentRoute.value.name).toBe('home');
    server.user = null; // the session expired on the server

    await expect(call(api.me())).rejects.toMatchObject({ code: 'UNAUTHENTICATED' });

    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('login'));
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

    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('passwordChange'));
    expect(router.currentRoute.value.query).toEqual({ redirect: '/' });
  });
});
