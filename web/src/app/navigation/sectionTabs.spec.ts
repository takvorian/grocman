import { describe, expect, it } from 'vitest';
import type { RouteLocationNormalized } from 'vue-router';
import type { Permission } from '@/api';
import { breadcrumbKeys, requiredPermissions } from './access';
import { isGroup, NAVIGATION, type NavigationEntry, type NavigationPage } from './navigation';
import { locateTab, sectionPermissions, SETTINGS_SECTION, visibleTabs, type TabbedSection } from './sectionTabs';

function route(name: string, metas: { permissions?: Permission[]; titleKey?: string }[] = [{}]) {
  return { name, meta: metas.at(-1) ?? {}, matched: metas.map((meta) => ({ meta })) } as unknown as
    RouteLocationNormalized;
}

const holding = (...held: Permission[]) => (needed: readonly Permission[]) =>
  needed.length === 0 || needed.some((permission) => held.includes(permission));

describe('tabs of the settings (W23.1, Q-SEC-7)', () => {
  it('W23.1: the tab table holds every tab in the order of the specification; no route name starts another', () => {
    const routes = SETTINGS_SECTION.tabs.map((tab) => tab.route);
    expect(routes).toEqual(['settingsGeneral', 'settingsStock', 'settingsShopping', 'settingsCooking',
      'settingsNotifications', 'settingsBarcode', 'settingsLabels', 'settingsUsers', 'settingsTexts', 'settingsImport',
      'settingsSystem']);
    expect(routes.filter((name) => routes.some((other) => other !== name && other.startsWith(name)))).toEqual([]);
  });

  it('W23.1: a route belongs to a tab by its name or as a sub-page (tab name plus an upper-case letter)', () => {
    expect(locateTab('settingsUsers')).toMatchObject({ tab: { route: 'settingsUsers' }, exact: true });
    expect(locateTab('settingsUsersRoles')).toMatchObject({ tab: { route: 'settingsUsers' }, exact: false });
    expect(locateTab('settingsUsersroles')).toBeUndefined();
    expect(locateTab('settings')).toBeUndefined();
    expect(locateTab(undefined)).toBeUndefined();
  });

  it('W23.1, Q-SEC-7: a tab is visible when its route exists and the user holds one of its permissions', () => {
    const exists = (name: string) => ['settingsGeneral', 'settingsUsers', 'settingsSystem'].includes(name);
    expect(visibleTabs(SETTINGS_SECTION, exists, holding('SETTINGS_ADMIN')).map((tab) => tab.route))
      .toEqual(['settingsGeneral', 'settingsSystem']);
    expect(visibleTabs(SETTINGS_SECTION, exists, holding('USER_ADMIN')).map((tab) => tab.route))
      .toEqual(['settingsUsers']);
    expect(visibleTabs(SETTINGS_SECTION, () => false, holding('SETTINGS_ADMIN', 'USER_ADMIN'))).toEqual([]);
  });

  it('Q-SEC-7: tab pages and their sub-pages need the tab\'s permissions plus their own', () => {
    expect(requiredPermissions(route('settingsGeneral'))).toEqual([['SETTINGS_ADMIN']]);
    expect(requiredPermissions(route('settingsUsersRoles', [{ permissions: ['SETTINGS_ADMIN'] }])))
      .toEqual([['USER_ADMIN'], ['SETTINGS_ADMIN']]);
  });

  it('W00.1, W23.1: the path of a tab is settings › tab, of a sub-page also its own title', () => {
    expect(breadcrumbKeys(route('settingsGeneral'))).toEqual(['web.nav.settings', 'web.settings.tab.general']);
    expect(breadcrumbKeys(route('settingsUsersRoles', [{ titleKey: 'web.test.roles' }])))
      .toEqual(['web.nav.settings', 'web.settings.tab.users', 'web.test.roles']);
    expect(breadcrumbKeys(route('settingsTexts', [{ titleKey: 'web.test.ignored' }])))
      .toEqual(['web.nav.settings', 'web.settings.tab.texts']);
    expect(breadcrumbKeys(route('settingsUsers'), [], [SETTINGS_SECTION])).toEqual(['web.settings.tab.users']);
  });

  it('Q-SEC-7: the navigation entry "Settings" needs exactly the permissions of its tabs', () => {
    const entry = NAVIGATION.filter((item): item is NavigationEntry => !isGroup(item))
      .find((item) => item.route === SETTINGS_SECTION.route);
    const ofTabs = new Set(SETTINGS_SECTION.tabs.flatMap((tab) => tab.permissions));
    expect(new Set(entry?.permissions)).toEqual(ofTabs);
    expect(ofTabs).toEqual(new Set(['SETTINGS_ADMIN', 'USER_ADMIN']));
    const openTab: TabbedSection = { ...SETTINGS_SECTION,
      tabs: [...SETTINGS_SECTION.tabs, { ...(SETTINGS_SECTION.tabs[0] as NavigationPage), route: 'settingsOpen', permissions: [] }] };
    expect(sectionPermissions(openTab)).toEqual([]);
  });
});
