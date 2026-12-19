import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import { defineFeature } from '@/app/features/feature';
import { FEATURES } from '@/app/features/registry';
import { renderApp } from '@/test/app';
import { jsonResponse, testUser, withPermissions } from '@/test/fakeServer';
import { DARK_SCHEME_CLASS } from '@/shared/composables/useColorScheme';
import { reportedMissingKeys } from '@/shared/i18n';

/** A feature that exists only in this test: how a later package registers pages (CLAUDE.md, web conventions). */
const TestPage = defineComponent({ setup: () => () => h('p', { 'data-testid': 'test-page' }) });
const testFeature = defineFeature({
  name: 'testOnly',
  routes: [
    { path: 'stock', name: 'stock', component: TestPage },
    { path: 'keys', name: 'keys', component: TestPage },
  ],
});
const features = [...FEATURES, testFeature];

/** Clicks the visible label of a menu item, as a user does. */
async function chooseMenuItem(user: ReturnType<typeof userEvent.setup>, name: string): Promise<void> {
  const item = await screen.findByRole('menuitem', { name });
  await user.click(within(item).getByText(name));
}

function navigation() {
  return within(screen.getAllByRole('navigation', { name: 'Navigation' })[0] as HTMLElement);
}

describe('shell (W00.1, W00.2, Q-SEC-7)', () => {
  it('W00.1: navigation, path, user menu and language switcher around the start page', async () => {
    const { view } = await renderApp('/', { user: testUser({ displayName: 'Alex Example' }) });
    expect(screen.getByRole('heading', { name: 'Start' })).toBeInTheDocument();
    expect(screen.getByText('Welcome, Alex Example.')).toBeInTheDocument();
    expect(navigation().getByRole('link', { name: 'Start' })).toHaveAttribute('aria-current', 'page');
    expect(within(screen.getByRole('navigation', { name: 'Path' })).getByText('Start')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'User menu of Alex Example' })).toBeInTheDocument();
    expect(screen.getByRole('group', { name: 'Language' })).toBeInTheDocument();
    expect(screen.getByRole('main')).toHaveAttribute('id', 'main-content');
    expect(screen.getByRole('link', { name: 'Skip to content' })).toHaveAttribute('href', '#main-content');
    // W00.4, W00.5 come later: their places are reserved and empty.
    expect(view.container.querySelector('[data-reserved="W00.4"]')).toBeEmptyDOMElement();
    expect(view.container.querySelector('[data-reserved="W00.5"]')).toBeEmptyDOMElement();
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it('W00.2: only entries of existing features are shown; a feature registers itself through its routes', async () => {
    await renderApp('/', { user: withPermissions('STOCK_READ', 'MASTERDATA_READ', 'USER_ADMIN'), features });
    const links = navigation().getAllByRole('link').map((link) => link.textContent.trim());
    expect(links).toEqual(['Start', 'Stock', 'Keys']);
    expect(navigation().getByText('Master data')).toBeInTheDocument();
    expect(navigation().queryByText('Settings')).not.toBeInTheDocument();
  });

  it('Q-SEC-7: entries without permission are hidden', async () => {
    await renderApp('/', { user: withPermissions(), features });
    const links = navigation().getAllByRole('link').map((link) => link.textContent.trim());
    expect(links).toEqual(['Start', 'Keys']);
  });

  it('Q-SEC-7: a direct URL without permission shows "no access", an unknown URL "not found"', async () => {
    const { router } = await renderApp('/stock', { user: withPermissions(), features });
    expect(router.currentRoute.value.name).toBe('noAccess');
    expect(screen.getByRole('heading', { name: 'No access' })).toBeInTheDocument();

    await router.push('/does/not/exist');
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
    expect(within(screen.getByRole('navigation', { name: 'Path' })).getByText('Page not found')).toBeInTheDocument();
  });

  it('W00.1: the path shows group and page; a page with permission opens', async () => {
    await renderApp('/keys', { user: withPermissions(), features });
    expect(screen.getByTestId('test-page')).toBeInTheDocument();
    const path = within(screen.getByRole('navigation', { name: 'Path' }));
    expect(path.getAllByRole('listitem').map((item) => item.textContent.trim())).toEqual(['Master data', 'Keys']);
  });

  it('W00.1, Q-UX-1: on narrow screens the navigation opens as a menu and closes after a choice', async () => {
    const { router } = await renderApp('/', { user: withPermissions('STOCK_READ'), features });
    const user = userEvent.setup();
    const opener = screen.getByRole('button', { name: 'Open navigation' });
    expect(opener).toHaveAttribute('aria-expanded', 'false');

    await user.click(opener);
    const drawer = await screen.findByRole('dialog');
    expect(opener).toHaveAttribute('aria-expanded', 'true');
    await user.click(within(drawer).getByRole('link', { name: 'Stock' }));

    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('stock'));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    await user.click(opener);
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Close navigation' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('Q-UX-6: the colour scheme is switched in the user menu', async () => {
    await renderApp('/', { user: testUser() });
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: /User menu/ }));
    expect(await screen.findByRole('menuitem', { name: 'As the system' })).toBeInTheDocument();
    expect(screen.getByText('Colour scheme')).toBeInTheDocument();

    await chooseMenuItem(user, 'Dark');
    expect(document.documentElement.classList.contains(DARK_SCHEME_CLASS)).toBe(true);

    await user.click(screen.getByRole('button', { name: /User menu/ }));
    await chooseMenuItem(user, 'Light');
    expect(document.documentElement.classList.contains(DARK_SCHEME_CLASS)).toBe(false);
  });

  it('the profile entry appears once a feature registers the profile route', async () => {
    const profile = defineFeature({ name: 'profile', routes: [{ path: 'profile', name: 'profile', component: TestPage }] });
    const { router } = await renderApp('/', { user: testUser(), features: [...FEATURES, profile] });
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: /User menu/ }));
    await chooseMenuItem(user, 'Profile');
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('profile'));
  });

  it('W01: signing out from the user menu leads to the sign-in page', async () => {
    const { router, server } = await renderApp('/', { user: testUser() });
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: /User menu/ }));
    await chooseMenuItem(user, 'Sign out');

    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('login'));
    expect(server.requestsTo('POST', '/api/v1/auth/logout')).toHaveLength(1);
    expect(await screen.findByRole('button', { name: 'Sign in' })).toBeInTheDocument();
  });

  it('W00.3: switching the language changes texts and formats at once and stores it at the user', async () => {
    const { server } = await renderApp('/', { user: testUser({ version: 2, language: 'en' }) });
    server.on('PATCH', '/api/v1/me', async (request) => {
      const body = (await request.json()) as { language: string; version: number };
      server.user = testUser({ version: 3, language: body.language });
      return jsonResponse(server.user);
    });
    const today = new Date();
    const day = String(today.getDate()).padStart(2, '0');
    const month = String(today.getMonth() + 1).padStart(2, '0');
    expect(screen.getByText(`Today is ${month}/${day}/${today.getFullYear()}.`)).toBeInTheDocument();

    await userEvent.setup().click(screen.getByRole('button', { name: /Deutsch/ }));

    expect(await screen.findByText(`Heute ist der ${day}.${month}.${today.getFullYear()}.`)).toBeInTheDocument();
    expect(navigation().getByRole('link', { name: 'Start' })).toBeInTheDocument();
    expect(screen.getByRole('navigation', { name: 'Pfad' })).toBeInTheDocument();
    await vi.waitFor(() => expect(server.requestsTo('PATCH', '/api/v1/me')).toHaveLength(1));
    expect(await server.requestsTo('PATCH', '/api/v1/me')[0]?.json()).toEqual({ language: 'de', version: 2 });
  });

  it('W00.3: the language stored at the user is used at the next start', async () => {
    await renderApp('/', { user: testUser({ language: 'de' }), storedLanguage: 'en' });
    expect(screen.getByRole('heading', { name: 'Start' })).toBeInTheDocument();
    expect(screen.getByText(/^Willkommen/)).toBeInTheDocument();
  });

  it('a failed language switch keeps the current language', async () => {
    const { server, language } = await renderApp('/', { user: testUser() });
    server.on('GET', '/api/v1/i18n/de', () => Promise.reject(new TypeError('offline')));
    await userEvent.setup().click(screen.getByRole('button', { name: /Deutsch/ }));
    expect(language.current).toBe('en');
    expect(screen.getByText(/^Welcome/)).toBeInTheDocument();
  });
});
