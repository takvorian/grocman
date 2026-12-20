import type { Permission } from '@/api';
import { textKey, type TextKey } from '@/shared/i18n';
import type { NavigationPage } from './navigation';
import type { PermissionCheck, RouteCheck } from './access';

/**
 * A page of the navigation whose content is split into tabs (W23.1 settings): every tab is a page of its own (own
 * route, own lazy chunk, own permissions), the shell draws the tab bar above it. A tab is shown when a feature has
 * registered its route name and the user holds one of its permissions, like an entry of the navigation (W00.2).
 */
export interface TabbedSection {
  /** Route of the section's navigation entry; it leads to the first tab the user may open. */
  route: string;
  /** Text key of the tab bar's accessible name. */
  label: TextKey;
  tabs: readonly NavigationPage[];
}

const SETTINGS: readonly Permission[] = ['SETTINGS_ADMIN'];

/**
 * W23.1: the tabs of the settings in the order of the specification. Route names are fixed here for the features of
 * later milestones; no name is the start of another one's name. Sub-pages of a tab are named with the tab's route
 * name followed by an upper-case letter (`settingsUsersRoles`): they keep the tab selected and need its permissions
 * (plus their own `meta.permissions`).
 */
export const SETTINGS_SECTION: TabbedSection = {
  route: 'settings',
  label: textKey('web.settings.tabs'),
  tabs: [
    { key: textKey('web.settings.tab.general'), route: 'settingsGeneral', permissions: SETTINGS },
    { key: textKey('web.settings.tab.stock'), route: 'settingsStock', permissions: SETTINGS },
    { key: textKey('web.settings.tab.shopping'), route: 'settingsShopping', permissions: SETTINGS },
    { key: textKey('web.settings.tab.cooking'), route: 'settingsCooking', permissions: SETTINGS },
    { key: textKey('web.settings.tab.notifications'), route: 'settingsNotifications', permissions: SETTINGS },
    { key: textKey('web.settings.tab.barcode'), route: 'settingsBarcode', permissions: SETTINGS },
    { key: textKey('web.settings.tab.labels'), route: 'settingsLabels', permissions: SETTINGS },
    { key: textKey('web.settings.tab.users'), route: 'settingsUsers', permissions: ['USER_ADMIN'] },
    { key: textKey('web.settings.tab.texts'), route: 'settingsTexts', permissions: SETTINGS },
    { key: textKey('web.settings.tab.import'), route: 'settingsImport', permissions: SETTINGS },
    { key: textKey('web.settings.tab.system'), route: 'settingsSystem', permissions: SETTINGS },
  ],
};

export const TABBED_SECTIONS: readonly TabbedSection[] = [SETTINGS_SECTION];

/** Where a route belongs: its section and tab, and whether it is the tab's own page (not a sub-page). */
export interface LocatedTab {
  section: TabbedSection;
  tab: NavigationPage;
  exact: boolean;
}

const SUB_PAGE_START = /^[A-Z]/;

function belongsTo(routeName: string, tab: NavigationPage): boolean {
  return routeName === tab.route
    || (routeName.startsWith(tab.route) && SUB_PAGE_START.test(routeName.slice(tab.route.length)));
}

/** The tab a route belongs to: the tab's own route or a sub-page of it (`settingsUsers`, `settingsUsersRoles`). */
export function locateTab(routeName: unknown, sections: readonly TabbedSection[] = TABBED_SECTIONS):
  LocatedTab | undefined {
  if (typeof routeName !== 'string') {
    return undefined;
  }
  for (const section of sections) {
    const tab = section.tabs.find((candidate) => belongsTo(routeName, candidate));
    if (tab !== undefined) {
      return { section, tab, exact: tab.route === routeName };
    }
  }
  return undefined;
}

/**
 * Q-SEC-7: the permissions of the section's navigation entry: any permission of one of its tabs (empty, i.e. every
 * signed-in user, when one tab is open to everybody).
 */
export function sectionPermissions(section: TabbedSection): readonly Permission[] {
  if (section.tabs.some((tab) => tab.permissions.length === 0)) {
    return [];
  }
  return [...new Set(section.tabs.flatMap((tab) => tab.permissions))];
}

/** W23.1, Q-SEC-7: the tabs the user sees: registered by a feature and permitted. */
export function visibleTabs(section: TabbedSection, routeExists: RouteCheck, holdsAny: PermissionCheck):
  NavigationPage[] {
  return section.tabs.filter((tab) => routeExists(tab.route) && holdsAny(tab.permissions));
}
