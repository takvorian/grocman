import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/app';
import { jsonResponse, noContent, problemResponse, testUser } from '@/test/fakeServer';

const PENDING = testUser({ mustChangePassword: true, displayName: 'Administrator' });

async function fillIn(current: string, next: string, repeated: string): Promise<void> {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText('Current password'), current);
  await user.type(screen.getByLabelText('New password'), next);
  await user.type(screen.getByLabelText('Repeat the new password'), repeated);
  await user.click(screen.getByRole('button', { name: 'Change password' }));
}

describe('forced password change (W01.3, Q-SEC-8)', () => {
  it('W01.3: after the first sign-in only the password page opens, also by direct URL', async () => {
    const { router } = await renderApp('/settings', { user: PENDING });
    expect(router.currentRoute.value.name).toBe('passwordChange');
    expect(screen.getByRole('heading', { name: 'Choose a new password' })).toBeInTheDocument();
    expect(screen.queryByRole('navigation', { name: 'Navigation' })).not.toBeInTheDocument();

    await router.push('/');
    expect(router.currentRoute.value.name).toBe('passwordChange');
  });

  it('H3: the language can be switched on the password page too (stored at the user)', async () => {
    const { server } = await renderApp('/password', { user: PENDING });
    server.on('PATCH', '/api/v1/me', async (request) => {
      const body = (await request.json()) as { language: string };
      server.user = { ...PENDING, language: body.language, version: PENDING.version + 1 };
      return jsonResponse(server.user);
    });
    await userEvent.setup().click(screen.getByRole('radio', { name: 'Deutsch' }));
    expect(await screen.findByRole('heading', { name: 'Neues Passwort wählen' })).toBeInTheDocument();
    expect(screen.getByLabelText('Bisheriges Passwort')).toBeInTheDocument();
    expect(document.title).toBe('Neues Passwort wählen – GrocMan');
  });

  it('W01.3: signing in as administrator with a pending change leads to the password page first', async () => {
    const { router, server } = await renderApp('/login?redirect=/no-such-page');
    server.on('POST', '/api/v1/auth/login', () => {
      server.user = PENDING;
      return jsonResponse(PENDING);
    });
    const user = userEvent.setup();
    await user.type(screen.getByLabelText('User name'), 'admin');
    await user.type(screen.getByLabelText('Password'), 'development');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('passwordChange'));
    expect(router.currentRoute.value.query).toEqual({ redirect: '/no-such-page' });
  });

  it('W01.3: the new password is set and the requested page opens', async () => {
    const { router, server } = await renderApp('/?view=1', { user: PENDING });
    server.on('PUT', '/api/v1/me/password', async (request) => {
      expect(await request.json()).toEqual({ currentPassword: 'development', newPassword: 'a-long-password' });
      server.user = testUser();
      return noContent();
    });

    await fillIn('development', 'a-long-password', 'a-long-password');

    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/?view=1'));
    expect(await screen.findByRole('heading', { name: 'Start' })).toBeInTheDocument();
  });

  it('the repetition must match before anything is sent', async () => {
    const { server } = await renderApp('/password', { user: PENDING });
    await fillIn('development', 'a-long-password', 'another-password');
    expect(screen.getByText('The two new passwords differ.')).toBeInTheDocument();
    expect(server.requestsTo('PUT', '/api/v1/me/password')).toHaveLength(0);
  });

  it('D13: the password rules of the server are shown at the fields', async () => {
    const { server } = await renderApp('/password', { user: PENDING });
    server.on('PUT', '/api/v1/me/password', () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', {
      errors: [
        { field: 'currentPassword', code: 'WRONG_PASSWORD', message: 'The password is wrong.' },
        { field: 'newPassword', code: 'PASSWORD_TOO_SHORT', message: 'The password must have at least 8 characters.' },
      ],
    }));

    await fillIn('wrong', 'short', 'short');

    expect(await screen.findByText('The password is wrong.')).toBeInTheDocument();
    expect(screen.getByText('The password must have at least 8 characters.')).toBeInTheDocument();
    expect(screen.getByLabelText('New password')).toHaveAttribute('aria-describedby', 'password-new-errors');
    expect(screen.queryByText('Invalid input.')).not.toBeInTheDocument();
  });

  it('other failures are reported above the button', async () => {
    const { server } = await renderApp('/password', { user: PENDING });
    server.on('PUT', '/api/v1/me/password', () => Promise.reject(new TypeError('offline')));
    await fillIn('development', 'a-long-password', 'a-long-password');
    expect(await screen.findByText('The password could not be changed. Please try again.')).toBeInTheDocument();

    server.on('PUT', '/api/v1/me/password', () => problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed.'));
    await userEvent.setup().click(screen.getByRole('button', { name: 'Change password' }));
    expect(await screen.findByText('Changed.')).toBeInTheDocument();
  });

  it('W01.3: the only other way out is signing out', async () => {
    const { router, server } = await renderApp('/password', { user: PENDING });
    await userEvent.setup().click(screen.getByRole('button', { name: 'Sign out' }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('login'));
    expect(server.requestsTo('POST', '/api/v1/auth/logout')).toHaveLength(1);
    expect(server.user).toBeNull();
  });

  it('without a pending change the password page forwards to the start page', async () => {
    const { router } = await renderApp('/password', { user: testUser() });
    expect(router.currentRoute.value.name).toBe('home');
  });
});
