import { screen } from '@testing-library/vue';
import type { RouteLocationNormalizedLoaded, Router } from 'vue-router';
import { settle } from './app';

/**
 * Waiting for the event itself instead of a deadline: a lazily loaded module (a page, the menu) takes as long as it
 * takes on a busy machine; only the time limit of the test ends the wait.
 */

/** Resolves once the attribute has the value (`aria-expanded` of a menu button: the menu is open). */
export function attributeSet(element: Element, name: string, value: string): Promise<void> {
  return new Promise((resolve) => {
    const observer = new MutationObserver(check);
    function check(): void {
      if (element.getAttribute(name) === value) {
        observer.disconnect();
        resolve();
      }
    }
    observer.observe(element, { attributes: true, attributeFilter: [name] });
    check();
  });
}

/** Resolves at the end of the next navigation to the path; call it before the action that navigates. */
export function arrivalAt(router: Router, path: string): Promise<void> {
  return new Promise((resolve) => {
    const remove = router.afterEach((to, _from, failure) => {
      if (to.path === path && failure === undefined) {
        remove();
        resolve();
      }
    });
  });
}

/** Resolves once `read` answers something for the page as it is, asked again after every change of the page. */
export function pageHas<T>(read: () => T | undefined): Promise<T> {
  return new Promise((resolve) => {
    const observer = new MutationObserver(check);
    function check(): void {
      const found = read();
      if (found !== undefined) {
        observer.disconnect();
        resolve(found);
      }
    }
    observer.observe(document, { attributes: true, childList: true, subtree: true });
    check();
  });
}

/**
 * Resolves with what the query finds, once it finds it: `onPage(() => screen.queryByRole('link', { name: 'Milk' }))`.
 * Several matches are none yet, as for `findBy…`: what leaves the page can stand there with what takes its place.
 */
export function onPage<T>(find: () => T | null): Promise<T> {
  return pageHas(() => {
    try {
      return find() ?? undefined;
    } catch {
      return undefined;
    }
  });
}

/** How often {@link pageBecomes} looks, in ms: what is typed into a field is no change of the document. */
const LOOK_AGAIN_MS = 50;

/** Resolves once the assertion holds, tried again and again without a deadline of its own. */
export function pageBecomes(assertion: () => unknown): Promise<void> {
  return new Promise((resolve) => {
    const check = (): void => {
      try {
        assertion();
      } catch {
        setTimeout(check, LOOK_AGAIN_MS);
        return;
      }
      resolve();
    };
    check();
  });
}

/** Resolves with the first element that matches the selector, once it is on the page (a component loaded lazily). */
export function appeared(selector: string): Promise<Element> {
  return pageHas(() => document.querySelector(selector) ?? undefined);
}

/** Resolves once the element has left the page (a menu: its closing transition has ended). */
export async function removed(element: Element): Promise<void> {
  await pageHas(() => !element.isConnected || undefined);
}

/** Resolves once the assertion holds for the current route, tried at once and at the end of every navigation. */
export async function routeIs(router: Router, assertion: (route: RouteLocationNormalizedLoaded) => void): Promise<void> {
  await new Promise<void>((resolve) => {
    let remove = (): void => undefined;
    const check = (): boolean => {
      try {
        assertion(router.currentRoute.value);
      } catch {
        return false;
      }
      remove();
      resolve();
      return true;
    };
    if (!check()) {
      remove = router.afterEach(() => void check());
    }
  });
  await settle(); // the page of the route is drawn
}

/** The heading of the page, once it has this name: its component is loaded and has read what it names. */
export function titleShown(name: string | RegExp): Promise<HTMLElement> {
  return pageHas(() => {
    const [title, ...others] = screen.queryAllByRole('heading', { level: 1, name });
    return others.length === 0 ? title : undefined;
  });
}
