/** The user types or chooses there: the focus is not taken away. */
const INPUTS = 'input, select, textarea';
/** A heading below this share of the window's height leaves too little of what it heads in view. */
const VIEW_SHARE = 0.5;

/**
 * W07.1, Q-UX-1: a list with the chosen record beside or (on narrow screens) below it: once the record is shown, its
 * heading (`tabindex="-1"`) gets the focus and comes into view, so that the choice is seen and read. The page moves
 * only when the heading is outside the view or far down. `focusBefore` is what had the focus when the record was
 * chosen: a field the user entered while the record was loading keeps it. Not for the record the page starts with.
 */
export function revealHeading(heading: HTMLElement | null, focusBefore: Element | null): void {
  const active = document.activeElement;
  if (heading === null || (active !== focusBefore && active?.matches(INPUTS) === true)) {
    return;
  }
  heading.focus({ preventScroll: true });
  const { top } = heading.getBoundingClientRect();
  if (top < 0 || top > window.innerHeight * VIEW_SHARE) {
    heading.scrollIntoView({ block: 'start' });
  }
}
