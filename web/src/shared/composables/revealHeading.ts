/** A heading below this share of the window's height leaves too little of what it heads in view. */
const VIEW_SHARE = 0.5;

/**
 * W07.1, Q-UX-1: a list with the chosen record beside or (on narrow screens) below it: once the record is shown, its
 * heading (`tabindex="-1"`) gets the focus and comes into view, so that the choice is seen and read. The page moves
 * only when the heading is outside the view, or far down with a section that is not in view as a whole. `focusBefore`
 * is what had the focus when the record was chosen: if the user has gone elsewhere while it was loading (a field, an
 * open menu), the focus stays there. Not for the record the page starts with.
 */
export function revealHeading(heading: HTMLElement | null, focusBefore: Element | null): void {
  const active = document.activeElement;
  if (heading === null || (active !== focusBefore && active !== document.body)) {
    return;
  }
  heading.focus({ preventScroll: true });
  const { top } = heading.getBoundingClientRect();
  const end = heading.closest('section')?.getBoundingClientRect().bottom ?? Infinity;
  if (top < 0 || (top > window.innerHeight * VIEW_SHARE && end > window.innerHeight)) {
    heading.scrollIntoView({ block: 'start' });
  }
}
