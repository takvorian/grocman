const MODAL = '[aria-modal="true"]';

/**
 * W04.4, W27.1: whether a key pressed on `target` belongs to `place`, a page or a dialog. With the focus on nothing it
 * goes to the page, or to the dialog that is open above it.
 */
export function takesKeys(place: HTMLElement | null, target: EventTarget | null): boolean {
  if (place === null) {
    return false;
  }
  return target === document.body
    ? [...document.querySelectorAll(MODAL)].every((modal) => modal.contains(place))
    : target instanceof Node && place.contains(target);
}
