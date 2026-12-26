import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import { defineFeature } from '@/app/features/feature';
import { FEATURES } from '@/app/features/registry';
import { renderApp } from '@/test/app';
import { onPage, routeIs } from '@/test/events';
import { jsonResponse, problemResponse, testUser, withPermissions } from '@/test/fakeServer';
import { LANGUAGE_STORAGE_KEY } from '@/app/stores/language';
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
  const item = await onPage(() => screen.queryByRole('menuitem', { name }));
  await user.click(within(item).getByText(name));
}

function navigation() {
  return within(screen.getAllByRole('navigation', { name: 'Navigation' })[0] as HTMLElement);
}

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllEnvs();
});

describe('shell (W00.1, W00.2, Q-SEC-7)', () => {
  it('W00.1: navigation, path, user menu and language switcher around the start page', async () => {
    const { view } = await renderApp('/', { user: testUser({ displayName: 'Alex Example' }) });
    expect(screen.getByRole('heading', { name: 'Start' })).toBeInTheDocument();
    expect(screen.getByText('Welcome, Alex Example.')).toBeInTheDocument();
    expect(navigation().getByRole('link', { name: 'Start' })).toHaveAttribute('aria-current', 'page');
    expect(within(screen.getByRole('navigation', { name: 'Path' })).getByText('Start')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'User menu of Alex Example' })).toBeInTheDocument();
    expect(screen.getByRole('radiogroup', { name: 'Language' })).toBeInTheDocument();
    expect(screen.getByRole('main')).toHaveAttribute('id', 'main-content');
    expect(document.title).toBe('Start – GrocMan');
    // W00.4, W00.5 come later: their places are reserved and empty.
    expect(view.container.querySelector('[data-reserved="W00.4"]')).toBeEmptyDOMElement();
    expect(view.container.querySelector('[data-reserved="W00.5"]')).toBeEmptyDOMElement();
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it('W00.2: only entries of existing features are shown; a feature registers itself through its routes', async () => {
    await renderApp('/', { user: withPermissions('STOCK_READ', 'MASTERDATA_READ', 'USER_ADMIN'), features });
    const links = navigation().getAllByRole('link').map((link) => link.textContent.trim());
    // Settings: registered by the settings feature (W23), opened with USER_ADMIN; the others have no feature yet.
    expect(links).toEqual(['Start', 'Stock', 'Products', 'Units', 'Locations & containers', 'Actions & states', 'Stores',
      'Product groups', 'Keys', 'Labels', 'Settings']);
    expect(navigation().getByText('Master data')).toBeInTheDocument();
    expect(navigation().queryByText('Recipes')).not.toBeInTheDocument();
  });

  it('Q-SEC-7: entries without permission are hidden', async () => {
    await renderApp('/', { user: withPermissions(), features });
    const links = navigation().getAllByRole('link').map((link) => link.textContent.trim());
    expect(links).toEqual(['Start', 'Keys']);
  });

  it('Q-SEC-7, H9: a direct URL without permission shows "no access" under that URL, an unknown URL "not found"',
    async () => {
      const { router } = await renderApp('/stock?view=all', { user: withPermissions(), features });
      expect(router.currentRoute.value.fullPath).toBe('/stock?view=all');
      expect(screen.getByRole('heading', { name: 'No access' })).toBeInTheDocument();
      expect(screen.queryByTestId('test-page')).not.toBeInTheDocument();
      expect(document.title).toBe('No access – GrocMan');

      await router.push('/does/not/exist');
      expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
      expect(within(screen.getByRole('navigation', { name: 'Path' })).getByText('Page not found')).toBeInTheDocument();
      expect(document.title).toBe('Page not found – GrocMan');
    });

  it('H9: the same URL opens once the permission is there (reload after it was granted)', async () => {
    await renderApp('/stock', { user: withPermissions('STOCK_READ'), features });
    expect(screen.getByTestId('test-page')).toBeInTheDocument();
    expect(document.title).toBe('Stock – GrocMan');
  });

  it('H5: the skip link moves the focus to the content without changing the URL', async () => {
    const { router } = await renderApp('/', { user: testUser() });
    await userEvent.setup().click(screen.getByRole('link', { name: 'Skip to content' }));
    expect(document.activeElement).toBe(screen.getByRole('main'));
    expect(router.currentRoute.value.fullPath).toBe('/');
    expect(router.currentRoute.value.hash).toBe('');
  });

  it('W00.7: a page swap that took the focus away moves it to the content; a navigation link keeps it',
    async () => {
      const { router } = await renderApp('/stock', { user: withPermissions('STOCK_READ'),
        features: [...FEATURES, testFeature] });
      const user = userEvent.setup();
      await user.click(screen.getAllByRole('link', { name: 'Keys' })[0] as HTMLElement);
      await routeIs(router, (route) => expect(route.path).toBe('/keys'));
      expect(screen.getAllByRole('link', { name: 'Keys' })[0]).toHaveFocus(); // as before: the link stays focused
      (document.activeElement as HTMLElement).blur();
      await router.push('/stock');
      await vi.waitFor(() => expect(screen.getByRole('main')).toHaveFocus()); // no heading on this page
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
    expect(opener).not.toHaveAttribute('aria-controls');

    await user.click(opener);
    const drawer = await screen.findByRole('dialog', { name: 'Navigation' });
    expect(opener).toHaveAttribute('aria-expanded', 'true');
    expect(opener).toHaveAttribute('aria-controls', drawer.id);
    await user.click(within(drawer).getByRole('link', { name: 'Stock' }));

    await routeIs(router, (route) => expect(route.name).toBe('stock'));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(document.activeElement).toBe(opener);

    await user.click(opener);
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Close navigation' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(document.activeElement).toBe(opener);
  });

  it('F3: the drawer takes the focus, keeps it inside, makes the page inert and gives it back on Escape', async () => {
    const { view } = await renderApp('/', { user: withPermissions('STOCK_READ'), features });
    const user = userEvent.setup();
    const opener = screen.getByRole('button', { name: 'Open navigation' });
    await user.click(opener);
    const drawer = await screen.findByRole('dialog', { name: 'Navigation' });
    const close = within(drawer).getByRole('button', { name: 'Close navigation' });
    const links = within(drawer).getAllByRole('link');
    const last = links[links.length - 1] as HTMLElement;

    await vi.waitFor(() => expect(document.activeElement).toBe(close));
    expect(view.container).toHaveAttribute('inert');

    last.focus();
    await user.tab();
    expect(document.activeElement).toBe(close);
    await user.tab({ shift: true });
    expect(document.activeElement).toBe(last);

    await user.keyboard('{Escape}');
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(document.activeElement).toBe(opener);
    expect(view.container).not.toHaveAttribute('inert');
  });

  it('N3: widening to the desktop layout closes the drawer, lifts inert and puts the focus on the content',
    async () => {
      const listeners: ((event: MediaQueryListEvent) => void)[] = [];
      vi.spyOn(window, 'matchMedia').mockImplementation((query: string) => ({
        matches: false, media: query, onchange: null,
        addEventListener: (_type: string, listener: (event: MediaQueryListEvent) => void) => listeners.push(listener),
        removeEventListener: () => undefined, addListener: () => undefined, removeListener: () => undefined,
        dispatchEvent: () => false,
      }) as unknown as MediaQueryList);
      const { view } = await renderApp('/', { user: withPermissions('STOCK_READ'), features });
      const user = userEvent.setup();
      const opener = screen.getByRole('button', { name: 'Open navigation' });
      await user.click(opener);
      await screen.findByRole('dialog', { name: 'Navigation' });
      await vi.waitFor(() => expect(view.container).toHaveAttribute('inert'));

      // The desktop layout hides the menu button.
      Object.defineProperty(opener, 'checkVisibility', { value: () => false });
      listeners.forEach((listener) => listener({ matches: true, media: '(min-width: 1024px)' } as MediaQueryListEvent));

      await vi.waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
      expect(view.container).not.toHaveAttribute('inert');
      expect(document.activeElement).toBe(screen.getByRole('main'));
    });

  it('F3: the user menu tells whether it is open and points at the menu only while it exists', async () => {
    await renderApp('/', { user: testUser() });
    const user = userEvent.setup();
    const button = screen.getByRole('button', { name: /User menu/ });
    expect(button).toHaveAttribute('aria-haspopup', 'menu');
    expect(button).toHaveAttribute('aria-expanded', 'false');
    expect(button).not.toHaveAttribute('aria-controls');

    await user.click(button);
    await screen.findByRole('menuitem', { name: 'Dark' });
    await vi.waitFor(() => expect(button).toHaveAttribute('aria-expanded', 'true'));
    const controlled = button.getAttribute('aria-controls') ?? '';
    expect(document.getElementById(controlled)).toContainElement(screen.getByRole('menuitem', { name: 'Dark' }));

    await user.keyboard('{Escape}');
    await vi.waitFor(() => expect(button).toHaveAttribute('aria-expanded', 'false'));
    expect(button).not.toHaveAttribute('aria-controls');
    expect(document.activeElement).toBe(button);

    await user.click(button);
    await chooseMenuItem(user, 'Dark');
    await vi.waitFor(() => expect(button).toHaveAttribute('aria-expanded', 'false'));
    expect(document.activeElement).toBe(button);
  });

  it('Q-UX-6: the colour scheme is switched in the user menu', async () => {
    await renderApp('/', { user: testUser() });
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: /User menu/ }));
    expect(await screen.findByRole('menuitem', { name: 'System' })).toBeInTheDocument();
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
    await routeIs(router, (route) => expect(route.name).toBe('profile'));
  });

  it('W01: signing out from the user menu leads to the sign-in page', async () => {
    const { router, server } = await renderApp('/', { user: testUser() });
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: /User menu/ }));
    await chooseMenuItem(user, 'Sign out');

    await routeIs(router, (route) => expect(route.name).toBe('login'));
    expect(server.requestsTo('POST', '/api/v1/auth/logout')).toHaveLength(1);
    expect(await screen.findByRole('button', { name: 'Sign in' })).toBeInTheDocument();
  });

  it('W00.3: switching the language changes texts and formats at once and stores it at the user', async () => {
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-18T12:00:00Z') });
    const { server } = await renderApp('/', { user: testUser({ version: 2, language: 'en' }) });
    server.on('PATCH', '/api/v1/me', async (request) => {
      const body = (await request.json()) as { language: string; version: number };
      server.user = testUser({ version: 3, language: body.language });
      return jsonResponse(server.user);
    });
    expect(screen.getByText('Today is 12/18/2026.')).toBeInTheDocument();

    await userEvent.setup().click(screen.getByRole('radio', { name: 'Deutsch' }));

    expect(await screen.findByText('Heute ist der 18.12.2026.')).toBeInTheDocument();
    expect(navigation().getByRole('link', { name: 'Start' })).toBeInTheDocument();
    expect(screen.getByRole('navigation', { name: 'Pfad' })).toBeInTheDocument();
    expect(document.title).toBe('Start – GrocMan');
    expect(server.requestsTo('PATCH', '/api/v1/me')).toHaveLength(1);
    expect(await server.requestsTo('PATCH', '/api/v1/me')[0]?.json()).toEqual({ language: 'de', version: 2 });
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('de');
  });

  it('L4: the start page shows today in the installation time zone, not in the browser one', async () => {
    vi.stubEnv('TZ', 'America/Los_Angeles');
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-18T23:30:00Z') });
    await renderApp('/', { user: testUser() });
    expect(screen.getByText('Today is 12/19/2026.')).toBeInTheDocument();
  });

  it('N2: a choice made while a slow switch runs is not lost; the last choice wins', async () => {
    const { server, language } = await renderApp('/', { user: testUser() });
    let releaseFirst: () => void = () => undefined;
    const firstSaved = new Promise<void>((resolve) => { releaseFirst = resolve; });
    server.on('PATCH', '/api/v1/me', async (request) => {
      const body = (await request.json()) as { language: string; version: number };
      if (body.language === 'de') {
        await firstSaved;
      }
      server.user = testUser({ language: body.language, version: body.version + 1 });
      return jsonResponse(server.user);
    });
    const user = userEvent.setup();
    await user.click(screen.getByRole('radio', { name: 'Deutsch' }));
    await vi.waitFor(() => expect(server.requestsTo('PATCH', '/api/v1/me')).toHaveLength(1));
    await user.click(screen.getByRole('radio', { name: 'English' }));
    releaseFirst();

    await vi.waitFor(() => expect(server.requestsTo('PATCH', '/api/v1/me')).toHaveLength(2));
    await vi.waitFor(() => expect(language.current).toBe('en'));
    expect(server.user?.language).toBe('en');
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('en');
    expect(await screen.findByRole('heading', { name: 'Start' })).toBeInTheDocument();
  });

  it('W00.3: the language stored at the user is used at the next start', async () => {
    await renderApp('/', { user: testUser({ language: 'de' }), storedLanguage: 'en' });
    expect(screen.getByRole('heading', { name: 'Start' })).toBeInTheDocument();
    expect(screen.getByText(/^Willkommen/)).toBeInTheDocument();
  });

  it('a failed text download keeps the current language and says so', async () => {
    const { server, language } = await renderApp('/', { user: testUser() });
    server.on('GET', '/api/v1/i18n/de', () => Promise.reject(new TypeError('offline')));
    await userEvent.setup().click(screen.getByRole('radio', { name: 'Deutsch' }));
    expect(await screen.findByText('The language could not be changed. Please try again.')).toBeInTheDocument();
    expect(language.current).toBe('en');
    expect(screen.getByText(/^Welcome/)).toBeInTheDocument();
    expect(server.requestsTo('PATCH', '/api/v1/me')).toHaveLength(0);
  });

  it.each([
    ['500', () => problemResponse(500, 'INTERNAL_ERROR', 'Internal error.')],
    ['400', () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid.', {
      errors: [{ field: 'language', code: 'LANGUAGE_UNKNOWN', message: 'Unknown language.' }],
    })],
    ['no connection', () => Promise.reject(new TypeError('offline'))],
  ])('F2: when saving the language at the user fails (%s), nothing changes and a message says so', async (_case,
    answer) => {
    const { server, language, session } = await renderApp('/', { user: testUser({ language: 'en' }),
      storedLanguage: 'en' });
    server.on('PATCH', '/api/v1/me', answer);
    const user = userEvent.setup();
    await user.click(screen.getByRole('radio', { name: 'Deutsch' }));

    const message = await screen.findByText('The language could not be changed. Please try again.');
    expect(language.current).toBe('en');
    expect(screen.getByText(/^Welcome/)).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'English' })).toBeChecked();
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('en');
    expect(session.user?.language).toBe('en');

    await user.click(within(message.closest('.ui-message') as HTMLElement)
      .getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText('The language could not be changed. Please try again.')).not.toBeInTheDocument();
  });
});
