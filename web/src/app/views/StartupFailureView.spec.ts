import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderApp, settle } from '@/test/app';
import { routeIs } from '@/test/events';
import { problemResponse, testUser } from '@/test/fakeServer';
import { expectBusyWithFocus, expectReady } from '@/test/pageActions';
import { reportedMissingKeys } from '@/shared/i18n';

const UNREACHABLE = 'The server cannot be reached.';
const htmlBadGateway = () => new Response('<html><body>502 Bad Gateway</body></html>',
  { status: 502, headers: { 'Content-Type': 'text/html' } });
const offline = () => Promise.reject(new TypeError('Failed to fetch'));

describe('start without a reachable server (F1)', () => {
  it.each([
    ['/me answers 500', '/api/v1/me', () => problemResponse(500, 'INTERNAL_ERROR', 'Internal error.')],
    ['/me answers an HTML 502', '/api/v1/me', htmlBadGateway],
    ['/me cannot be reached', '/api/v1/me', offline],
    ['the languages fail', '/api/v1/i18n/languages', () => problemResponse(500, 'INTERNAL_ERROR', 'Internal error.')],
    ['the texts fail', /^\/api\/v1\/i18n\/[a-z]{2}$/, () => problemResponse(503, 'UNAVAILABLE', 'Unavailable.')],
    ['nothing can be reached', /^\/api\/v1\/.*/, offline],
  ])('F1: %s → "server cannot be reached" with a retry, no raw keys, no sign-in page', async (_case, path, answer) => {
    const { router } = await renderApp('/login', { features: undefined, before: (server) => {
      server.on('GET', path, answer);
    } });
    expect(screen.getByRole('heading', { name: UNREACHABLE })).toBeInTheDocument();
    expect(screen.getByText('Please check the connection and try again.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
    expect(screen.queryByLabelText('User name')).not.toBeInTheDocument();
    expect(router.currentRoute.value.name).not.toBe('login');
    expect(document.title).toBe(`${UNREACHABLE} – GrocMan`);
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it('F1: without any server text the message is in the built-in language of the browser choice', async () => {
    await renderApp('/', { storedLanguage: 'de', before: (server) => server.on('GET', /^\/api\/v1\/.*/, offline) });
    expect(screen.getByRole('heading', { name: 'Der Server ist nicht erreichbar.' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Erneut versuchen' })).toBeInTheDocument();
  });

  it('F1: a signed-in user with a transient 500 is not signed out; "try again" opens the requested page', async () => {
    let failing = true;
    const { router, server } = await renderApp('/does/not/exist?x=1', {
      user: testUser({ displayName: 'Alex' }),
      before: (fake) => fake.on('GET', '/api/v1/me', () => (failing
        ? problemResponse(500, 'INTERNAL_ERROR', 'Internal error.')
        : new Response(JSON.stringify(fake.user), { headers: { 'Content-Type': 'application/json' } }))),
    });
    expect(screen.getByRole('heading', { name: UNREACHABLE })).toBeInTheDocument();
    expect(server.requestsTo('POST', '/api/v1/auth/logout')).toHaveLength(0);

    failing = false;
    await userEvent.setup().click(screen.getByRole('button', { name: 'Try again' }));

    await routeIs(router, (route) => expect(route.fullPath).toBe('/does/not/exist?x=1'));
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'User menu of Alex' })).toBeInTheDocument();
  });

  it('F1, Q-UX-1: while "try again" runs the page stays and its button has the focus, also when it fails again', async () => {
    const answers: ((response: Response) => void)[] = [];
    let first = true;
    const { server } = await renderApp('/', { user: testUser({ displayName: 'Alex' }), before: (fake) => {
      fake.on('GET', '/api/v1/me', () => {
        if (first) {
          first = false;
          return offline();
        }
        return new Promise((resolve) => answers.push(resolve));
      });
    } });
    const retry = () => screen.getByRole('button', { name: 'Try again' });
    const press = async (attempts: number) => {
      await userEvent.setup().click(retry());
      await vi.waitFor(() => expect(answers).toHaveLength(attempts));
      await settle();
      expect(screen.getByRole('heading', { name: UNREACHABLE })).toBeInTheDocument();
      expectBusyWithFocus(retry());
    };
    await press(1);
    answers[0]?.(htmlBadGateway());
    await vi.waitFor(() => expectReady(retry()));
    expect(retry()).toHaveFocus();
    await press(2);
    answers[1]?.(new Response(JSON.stringify(server.user), { headers: { 'Content-Type': 'application/json' } }));
    expect(await screen.findByRole('button', { name: 'User menu of Alex' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: UNREACHABLE })).toBeNull();
    await vi.waitFor(() => expect(document.body).not.toHaveFocus());
  });

  it('F1, Q-UX-1: when "try again" leads to the sign-in page, its heading takes the focus', async () => {
    let failing = true;
    await renderApp('/', { before: (fake) => fake.on('GET', '/api/v1/me', () => (failing ? offline()
      : problemResponse(401, 'UNAUTHENTICATED', 'Sign in.'))) });
    failing = false;
    await userEvent.setup().click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByLabelText('User name')).toBeInTheDocument();
    await vi.waitFor(() => expect(screen.getByRole('heading', { level: 1 })).toHaveFocus());
  });

  it('F1: only 401 means "not signed in": the sign-in page with the server texts', async () => {
    const { router } = await renderApp('/');
    expect(router.currentRoute.value.name).toBe('login');
    expect(screen.getByLabelText('User name')).toBeInTheDocument();
  });
});
