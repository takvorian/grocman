import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';
import { renderApp } from '@/test/app';
import { withPermissions, type FakeServer } from '@/test/fakeServer';
import { generalSettings, installSettingsServer } from '@/test/settings/settingsServer';
import homeFeature from '@/features/home/feature';
import settingsFeature from './feature';

/**
 * W23.1: the contract for the features of other packages: a feature registers a tab under the route name of the tab
 * table (and sub-pages named after it); the shell draws the tab bar above it, the page only its own header. Every test
 * names its features, so that the result does not depend on which features the build contains: the test-only
 * features use the real route names of other packages only in lists without the real features.
 */
const page = (title: string) => defineComponent({ setup: () => () => h('h1', title) });
const usersFeature = defineFeature({
  name: 'testUsers',
  routes: [
    { path: 'settings/users', name: 'settingsUsers', component: page('Users page') },
    { path: 'settings/users/roles', name: 'settingsUsersRoles', component: page('Roles page'),
      meta: { titleKey: textKey('web.test.roles') } },
  ],
});
const textsFeature = defineFeature({
  name: 'testTexts',
  routes: [{ path: 'settings/texts', name: 'settingsTexts', component: page('Texts page') }],
});
/** Only this package's tabs (general, system). */
const OWN = [settingsFeature];
/** Plus test-only stand-ins for the tabs of the users and texts packages. */
const ALL = [homeFeature, settingsFeature, usersFeature, textsFeature];
const TEST_TEXTS = { en: { 'web.test.roles': 'Roles' }, de: { 'web.test.roles': 'Rollen' } };

function prepare(server: FakeServer): void {
  installSettingsServer(server, generalSettings());
  server.extraTexts = TEST_TEXTS;
}

function tabBar() {
  return within(screen.getByRole('navigation', { name: 'Settings sections' }));
}

function tabNames(): string[] {
  return tabBar().getAllByRole('link').map((link) => link.textContent.trim());
}

function path(): string[] {
  return within(screen.getByRole('navigation', { name: 'Path' })).getAllByRole('listitem')
    .map((item) => item.textContent.trim());
}

describe('settings frame (W23.1, Q-SEC-7)', () => {
  it('W23.1: "Settings" in the navigation opens the first tab; tabs appear by registered route and permission',
    async () => {
      const { router } = await renderApp('/', { user: withPermissions('SETTINGS_ADMIN', 'USER_ADMIN'),
        features: ALL, before: prepare });
      const user = userEvent.setup();
      await user.click(within(screen.getAllByRole('navigation', { name: 'Navigation' })[0] as HTMLElement)
        .getByRole('link', { name: 'Settings' }));

      await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsGeneral'));
      expect(await screen.findByRole('heading', { name: 'General settings', level: 1 })).toBeInTheDocument();
      expect(tabNames()).toEqual(['General', 'Users & roles', 'Languages & texts', 'System']);
      expect(tabBar().getByRole('link', { name: 'General' })).toHaveAttribute('aria-current', 'page');
      expect(tabBar().getByRole('link', { name: 'System' })).not.toHaveAttribute('aria-current');
      expect(path()).toEqual(['Settings', 'General']);
      expect(document.title).toBe('General – GrocMan');
    });

  it('W23.1: without the features of later milestones only the own tabs are shown', async () => {
    await renderApp('/settings/system', { user: withPermissions('SETTINGS_ADMIN', 'USER_ADMIN'), features: OWN,
      before: prepare });
    expect(tabNames()).toEqual(['General', 'System']);
    expect(tabBar().getByRole('link', { name: 'System' })).toHaveAttribute('aria-current', 'page');
  });

  it('Q-SEC-7: a user with only USER_ADMIN sees no general tab and is led to the users tab', async () => {
    const { router } = await renderApp('/settings', { user: withPermissions('USER_ADMIN'), features: ALL,
      before: prepare });
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsUsers'));
    expect(await screen.findByRole('heading', { name: 'Users page' })).toBeInTheDocument();
    expect(tabNames()).toEqual(['Users & roles']);
  });

  it('Q-SEC-7: with no tab the user may open, "Settings" shows "no access"', async () => {
    const { router } = await renderApp('/settings', { user: withPermissions('USER_ADMIN'), features: OWN,
      before: prepare });
    expect(screen.getByRole('heading', { name: 'No access' })).toBeInTheDocument();
    expect(router.currentRoute.value.fullPath).toBe('/settings');
    expect(screen.queryByRole('navigation', { name: 'Settings sections' })).not.toBeInTheDocument();
  });

  it('Q-SEC-7: a tab opened by its URL without permission shows "no access" under the tab bar', async () => {
    const { router } = await renderApp('/settings/general', { user: withPermissions('USER_ADMIN'), features: ALL,
      before: prepare });
    expect(router.currentRoute.value.fullPath).toBe('/settings/general');
    expect(screen.getByRole('heading', { name: 'No access' })).toBeInTheDocument();
    expect(tabNames()).toEqual(['Users & roles']);
    expect(document.title).toBe('No access – GrocMan');
  });

  it('W23.1: a sub-page keeps its tab selected; path and title follow it', async () => {
    await renderApp('/settings/users/roles', { user: withPermissions('USER_ADMIN', 'SETTINGS_ADMIN'),
      features: ALL, before: prepare });
    expect(screen.getByRole('heading', { name: 'Roles page' })).toBeInTheDocument();
    expect(tabBar().getByRole('link', { name: 'Users & roles' })).toHaveAttribute('aria-current', 'true');
    expect(path()).toEqual(['Settings', 'Users & roles', 'Roles']);
    expect(document.title).toBe('Roles – GrocMan');
  });

  it('W23.1: the tab bar is used by keyboard; the focus stays on the tab, the page changes', async () => {
    const { router } = await renderApp('/settings/general', { user: withPermissions('SETTINGS_ADMIN', 'USER_ADMIN'),
      features: ALL, before: prepare });
    const user = userEvent.setup();
    const texts = tabBar().getByRole('link', { name: 'Languages & texts' });
    texts.focus();
    await user.keyboard('{Enter}');
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsTexts'));
    expect(await screen.findByRole('heading', { name: 'Texts page' })).toBeInTheDocument();
    expect(texts).toHaveFocus();
    expect(texts).toHaveAttribute('aria-current', 'page');
  });

  it('W23.1, W00.7: switching tabs with unsaved changes asks first', async () => {
    const { router } = await renderApp('/settings/general', { user: withPermissions('SETTINGS_ADMIN'), features: OWN,
      before: prepare });
    const user = userEvent.setup();
    await user.selectOptions(await screen.findByRole('combobox', { name: 'First day of the week' }), 'Monday');
    await user.click(tabBar().getByRole('link', { name: 'System' }));

    const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
    await vi.waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
    expect(router.currentRoute.value.name).toBe('settingsGeneral');

    await user.click(tabBar().getByRole('link', { name: 'System' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsSystem'));
  });
});
