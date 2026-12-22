import type { Router } from 'vue-router';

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
