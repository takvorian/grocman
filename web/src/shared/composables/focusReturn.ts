import { nextTick } from 'vue';

/** An element that takes the focus when the control an action started from is gone (`tabindex` needed). */
const HOME = '[data-focus-home]';

/** Nothing on the page has the keyboard: the focused element was removed or disabled. */
export function isFocusLost(): boolean {
  const active = document.activeElement;
  return active === null || active === document.body || active.matches(':disabled');
}

/** The page's heading, as after a navigation (AppShell). */
function pageHeading(): HTMLElement | null {
  const heading = document.querySelector<HTMLElement>('main h1');
  if (heading !== null) {
    heading.tabIndex = -1;
  }
  return heading;
}

/**
 * Q-UX-1, W00.7: an action that may remove or disable the control it started from (deleting a row through its menu)
 * calls this before it starts and the returned function when it is done. If the focus was lost meanwhile it goes back
 * to that control, else to the enclosing element marked with `data-focus-home` (the list), else to the page's heading:
 * never to `body`, where keyboard users would start again at the top. A focus the user has moved on stays.
 */
export function rememberFocus(): () => Promise<void> {
  const origin = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  const home = origin?.closest<HTMLElement>(HOME) ?? null;
  return async () => {
    await nextTick();
    for (const target of [() => origin, () => home, pageHeading]) {
      if (!isFocusLost()) {
        return;
      }
      target()?.focus(); // does nothing on an element that is gone or disabled
    }
  };
}
