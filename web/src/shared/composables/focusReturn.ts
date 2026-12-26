import { nextTick, watch } from 'vue';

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
 * never to `body`, where keyboard users would start again at the top. A focus the user has moved on stays. The way back
 * never scrolls: who scrolled on while the action ran stays there. `returnTo`: an element that comes before all these
 * (closing a message: where the user came from).
 */
export function rememberFocus(returnTo: HTMLElement | null = null): () => Promise<void> {
  const origin = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  const home = origin?.closest<HTMLElement>(HOME) ?? returnTo?.closest<HTMLElement>(HOME) ?? null;
  return async () => {
    await nextTick();
    for (const target of [() => returnTo, () => origin, () => home, pageHeading]) {
      if (!isFocusLost()) {
        return;
      }
      target()?.focus({ preventScroll: true }); // does nothing on an element that is gone or disabled
    }
  };
}

/**
 * Q-UX-1: a control that is disabled by something else than its own action (an answer without the selected row) while
 * it may have the focus. The focus then goes where `rememberFocus` leads; if the user is elsewhere nothing happens.
 * Call it in setup.
 */
export function returnFocusWhenDisabled(control: () => Element | null | undefined, disabled: () => boolean): void {
  watch(disabled, (now) => {
    if (now && document.activeElement !== null && control()?.contains(document.activeElement) === true) {
      void rememberFocus()();
    }
  });
}

/**
 * Q-UX-1, W00.7: runs an action whose pressed control is disabled or removed while it runs (`busy`): the browser takes
 * the focus from it, and in a dialog Escape would no longer reach it. Afterwards the focus is never on `body`: it is
 * where the action or the user put it, else on the message that says why the action was refused (`messageId`, asked
 * afterwards, `undefined` when there is none; the element needs `tabindex="-1"` and scrolls into view), else where `rememberFocus` returns it.
 * A refusal takes the focus from the pressed button too, never from a field. `useForm`, `useSettingEntries` and
 * `useDialogRequest` do this for every save.
 */
export async function keepingFocus<T>(action: () => Promise<T> | T, messageId?: () => string | undefined): Promise<T> {
  const pressed = document.activeElement;
  const restore = rememberFocus();
  try {
    return await action();
  } finally {
    await nextTick();
    const message = messageId?.();
    const onButton = pressed instanceof HTMLButtonElement && document.activeElement === pressed;
    if (message !== undefined && (isFocusLost() || onButton)) {
      document.getElementById(message)?.focus();
    }
    await restore();
  }
}
