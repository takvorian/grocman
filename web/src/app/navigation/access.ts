import type { RouteLocationNormalized } from 'vue-router';
import type { Permission } from '@/api';
import { pageStateTitle } from '@/shared/composables/pageState';
import type { TextKey } from '@/shared/i18n';
import { isGroup, NAVIGATION, type NavigationGroup, type NavigationItem, type NavigationPage } from './navigation';
import { locateTab, TABBED_SECTIONS, type TabbedSection } from './sectionTabs';

/** Whether the user holds one of the permissions (empty: signed in is enough). */
export type PermissionCheck = (permissions: readonly Permission[]) => boolean;
/** Whether a route of this name exists, i.e. its feature is registered. */
export type RouteCheck = (name: string) => boolean;

/** W00.2, Q-SEC-7: the navigation the user sees; pages without feature or permission and empty groups are left out. */
export function visibleNavigation(routeExists: RouteCheck, holdsAny: PermissionCheck,
  items: readonly NavigationItem[] = NAVIGATION): NavigationItem[] {
  const visible = (entry: NavigationPage) => routeExists(entry.route) && holdsAny(entry.permissions);
  return items.flatMap((item): NavigationItem[] => {
    if (!isGroup(item)) {
      return visible(item) ? [item] : [];
    }
    const children = item.children.filter(visible);
    return children.length > 0 ? [{ ...item, children }] : [];
  });
}

/** What a route needs is asked of the one shown, or of one a page wants to lead to (`router.resolve`). */
type PermittedRoute = Pick<RouteLocationNormalized, 'matched' | 'meta'> & { name?: unknown };

interface Located {
  entry: NavigationPage;
  group?: NavigationGroup;
}

/** The part of a page the address names (`partOf`), if any. */
export function partShown(route: Pick<RouteLocationNormalized, 'name' | 'hash'>,
  items: readonly NavigationItem[] = NAVIGATION): NavigationPage | undefined {
  return items.flatMap((item) => (isGroup(item) ? item.children : [item])).find(({ partOf }) =>
    partOf !== undefined && partOf.route === route.name && partOf.hash === route.hash);
}

function locate(routeName: unknown, items: readonly NavigationItem[]): Located | undefined {
  for (const item of items) {
    if (!isGroup(item)) {
      if (item.route === routeName) {
        return { entry: item };
      }
      continue;
    }
    const entry = item.children.find((child) => child.route === routeName);
    if (entry !== undefined) {
      return { entry, group: item };
    }
  }
  return undefined;
}

/**
 * Q-SEC-7: what a route needs. Each list is "one of these"; all lists must be met: the navigation entry of the route
 * (or the tab it belongs to, W23.1, or the entry it is `under`) and the `permissions` of every matched route record (so
 * that sub-pages can add their own).
 */
export function requiredPermissions(route: PermittedRoute,
  items: readonly NavigationItem[] = NAVIGATION, sections: readonly TabbedSection[] = TABBED_SECTIONS):
  (readonly Permission[])[] {
  const fromTable = locate(route.name, items)?.entry.permissions ?? locateTab(route.name, sections)?.tab.permissions
    ?? locate(route.meta.under, items)?.entry.permissions;
  const fromRoutes = route.matched.flatMap((record) => (record.meta.permissions === undefined
    ? [] : [record.meta.permissions]));
  return fromTable === undefined ? fromRoutes : [fromTable, ...fromRoutes];
}

/** Q-SEC-7: whether the user may open the route (navigation table and route records); else "no access" is shown. */
export function routePermitted(route: PermittedRoute, holdsAny: PermissionCheck,
  items: readonly NavigationItem[] = NAVIGATION): boolean {
  return requiredPermissions(route, items).every((permissions) => holdsAny(permissions));
}

function pathTo({ group, entry }: Located): TextKey[] {
  return group === undefined ? [entry.key] : [group.key, entry.key];
}

/**
 * W00.1: the text keys of the path to a page: group and entry of the navigation; for a tab (W23.1) the section's
 * entry, the tab and a sub-page's own title; for a page `under` an entry the entry and its own title; else the page's
 * own title.
 */
export function breadcrumbKeys(route: RouteLocationNormalized, items: readonly NavigationItem[] = NAVIGATION,
  sections: readonly TabbedSection[] = TABBED_SECTIONS): TextKey[] {
  const ownTitle = route.meta.titleKey === undefined ? [] : [route.meta.titleKey];
  const located = locate(partShown(route, items)?.route ?? route.name, items);
  if (located !== undefined) {
    return pathTo(located);
  }
  const above = locate(route.meta.under, items);
  if (above !== undefined) {
    return [...pathTo(above), ...ownTitle];
  }
  const tab = locateTab(route.name, sections);
  if (tab !== undefined) {
    const section = locate(tab.section.route, items)?.entry.key;
    return [...(section === undefined ? [] : [section]), tab.tab.key, ...(tab.exact ? [] : ownTitle)];
  }
  return ownTitle;
}

/**
 * W00.1, W00.7: the breadcrumb shown: the route's path, whose last entry the state of the page replaces when it shows
 * one in place of its content ("not found", `showPageState`).
 */
export function shownBreadcrumbKeys(route: RouteLocationNormalized): TextKey[] {
  const keys = breadcrumbKeys(route);
  const state = pageStateTitle().value;
  return state === undefined ? keys : [...keys.slice(0, -1), state];
}
