/**
 * M1-W0 (2), W00.7: a field is checked when it is left, and a message appearing under it moves everything below. When
 * the field was left by pressing on something else (mouse, pen or a tap), that press has not become a click yet: the
 * browser finds the element under the pointer again when it is released, so a "Save" button or the next check box
 * that moved away would never get the click. {@link afterPointerInteraction} therefore holds such work back until
 * the press has ended in a click (after every click handler, so a save started by it has already checked the form).
 * Leaving a field with the keyboard runs it at once.
 *
 * A press counts as running from `pointerdown` to its `click`. A tap sends `pointerup` before the mouse events that
 * move the focus and click, so the press only ends with the click, a key press, a `pointercancel` (scrolling) or, when
 * no click follows (a drag outside the window), {@link RELEASE_WITHOUT_CLICK_MS} after the pointer went up.
 */
export const RELEASE_WITHOUT_CLICK_MS = 500;

let pressing = false;
let installed = false;
let fallback: ReturnType<typeof setTimeout> | undefined;
const waiting: (() => void)[] = [];

function release(): void {
  clearTimeout(fallback);
  fallback = undefined;
  pressing = false;
  for (const work of waiting.splice(0)) {
    work();
  }
}

/** Starts watching presses (once per page); `useForm` calls it, so the press that leaves the first field counts. */
export function watchPointerPresses(): void {
  if (installed) {
    return;
  }
  installed = true;
  globalThis.addEventListener('pointerdown', () => {
    clearTimeout(fallback);
    pressing = true;
  }, { capture: true });
  globalThis.addEventListener('pointerup', () => {
    clearTimeout(fallback);
    fallback = setTimeout(release, RELEASE_WITHOUT_CLICK_MS);
  }, { capture: true });
  globalThis.addEventListener('pointercancel', release, { capture: true });
  globalThis.addEventListener('keydown', release, { capture: true });
  // Bubbling on the window: the last listener of the click, after the handlers of the clicked element; a handler
  // that stops the click's propagation still ends the press once the click is over.
  globalThis.addEventListener('click', () => {
    clearTimeout(fallback);
    fallback = setTimeout(release);
  }, { capture: true });
  globalThis.addEventListener('click', release);
}

/** Runs `work` now, or, while a pointer press is under way, once it has ended (see the module comment). */
export function afterPointerInteraction(work: () => void): void {
  watchPointerPresses();
  if (pressing) {
    waiting.push(work);
  } else {
    work();
  }
}
