const TAKES_OVER = ['wheel', 'touchstart', 'pointerdown', 'keydown'] as const;

/**
 * Brings `element` into view and keeps it there while what stands above it in `container` still changes its height (the answer of a
 * preview arrives), until the user does something: from then on the user decides what is shown. Answers how to stop.
 */
export function keepInView(element: HTMLElement, container: HTMLElement): () => void {
  const show = (): void => element.scrollIntoView?.({ block: 'center' });
  const observer = typeof ResizeObserver === 'undefined' ? undefined : new ResizeObserver(show); // the DOM of the tests has none
  function stop(): void {
    observer?.disconnect();
    TAKES_OVER.forEach((type) => document.removeEventListener(type, stop, true));
  }
  TAKES_OVER.forEach((type) => document.addEventListener(type, stop, true));
  observer?.observe(container);
  show();
  return stop;
}
