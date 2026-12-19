import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/app';
import { jsonResponse, problemResponse, testUser } from '@/test/fakeServer';
import { LANGUAGE_STORAGE_KEY } from '@/app/stores/language';
import { reportedMissingKeys } from '@/shared/i18n';

async function signIn(username: string, password: string): Promise<void> {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText('User name'), username);
  await user.type(screen.getByLabelText('Password'), password);
  await user.click(screen.getByRole('button', { name: 'Sign in' }));
}

describe('sign-in (W01)', () => {
  it('W01.1: user name, password, stay signed in, language switcher and the APK link; only sign-in texts', async () => {
    const { router, server } = await renderApp('/');
    expect(router.currentRoute.value.name).toBe('login');
    expect(screen.getByRole('heading', { name: 'GrocMan' })).toBeInTheDocument();
    expect(screen.getByText('Grocery Management System')).toBeInTheDocument();
    expect(screen.getByLabelText('User name')).toHaveAttribute('autocomplete', 'username');
    expect(screen.getByLabelText('Password')).toHaveAttribute('type', 'password');
    expect(screen.getByLabelText('Stay signed in')).not.toBeChecked();
    expect(screen.getByRole('group', { name: 'Language' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Download the Android app' }))
      .toHaveAttribute('href', '/download/grocman.apk');
    expect(server.requestsTo('GET', '/api/v1/i18n/en')).toHaveLength(1);
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it('W01.1: signs in and opens the originally requested page', async () => {
    const { router, server } = await renderApp('/no-such-page?x=1');
    expect(router.currentRoute.value.query).toEqual({ redirect: '/no-such-page?x=1' });
    server.on('POST', '/api/v1/auth/login', async (request) => {
      const body = (await request.json()) as { rememberMe: boolean };
      server.user = testUser({ displayName: 'Alex' });
      expect(body.rememberMe).toBe(true);
      return jsonResponse(server.user);
    });

    await userEvent.setup().click(screen.getByLabelText('Stay signed in'));
    await signIn('alex', 'secret');

    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/no-such-page?x=1'));
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
  });

  it('W01.2: a failure does not reveal whether user name or password was wrong', async () => {
    const { server, router } = await renderApp('/login');
    server.on('POST', '/api/v1/auth/login', () => problemResponse(401, 'INVALID_CREDENTIALS',
      'The user name or the password is wrong.'));

    await signIn('alex', 'wrong');

    expect(await screen.findByRole('alert')).toHaveTextContent('The user name or the password is wrong.');
    expect(screen.getByLabelText('Password')).toHaveValue('');
    expect(router.currentRoute.value.name).toBe('login');
  });

  it('W01.2, Q-SEC-4: the lock-out shows the waiting time of the answer in the chosen language', async () => {
    const { server } = await renderApp('/login', { storedLanguage: 'de' });
    server.on('POST', '/api/v1/auth/login', () => problemResponse(429, 'LOGIN_LOCKED', 'Gesperrt.',
      { headers: { 'Retry-After': '300' } }));
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Benutzername'), 'alex');
    await user.type(screen.getByLabelText('Passwort'), 'wrong');
    await user.click(screen.getByRole('button', { name: 'Anmelden' }));

    expect(await screen.findByRole('alert'))
      .toHaveTextContent('Zu viele Fehlversuche. Sie können sich in 5 Minuten wieder anmelden.');
  });

  it('a server that cannot be reached is reported', async () => {
    const { server } = await renderApp('/login');
    server.on('POST', '/api/v1/auth/login', () => Promise.reject(new TypeError('offline')));
    await signIn('alex', 'secret');
    expect(await screen.findByRole('alert'))
      .toHaveTextContent('The server cannot be reached. Please try again later.');
  });

  it('W00.7: field errors of the server stand at the field', async () => {
    const { server } = await renderApp('/login');
    server.on('POST', '/api/v1/auth/login', () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', {
      errors: [{ field: 'username', code: 'SIZE', message: 'At most 200 characters.' }],
    }));
    await signIn('a'.repeat(5), 'secret');
    expect(await screen.findByText('At most 200 characters.')).toBeInTheDocument();
    expect(screen.getByLabelText('User name')).toHaveAttribute('aria-describedby', 'login-username-errors');
  });

  it('W01.1, W00.3: the language switcher works before sign-in and the choice is remembered', async () => {
    const { language } = await renderApp('/login');
    await userEvent.setup().click(screen.getByRole('button', { name: /Deutsch/ }));

    expect(await screen.findByRole('button', { name: 'Anmelden' })).toBeInTheDocument();
    expect(screen.getByLabelText('Benutzername')).toBeInTheDocument();
    expect(language.current).toBe('de');
    expect(document.documentElement.lang).toBe('de');
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('de');
  });

  it('a signed-in user who opens the sign-in page goes to the start page', async () => {
    const { router } = await renderApp('/login', { user: testUser() });
    expect(router.currentRoute.value.name).toBe('home');
  });
});
