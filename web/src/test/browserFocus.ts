/**
 * Browsers take the focus from an element that becomes disabled (it goes to `body`); jsdom leaves it there, so a page
 * that loses the keyboard while a save runs would pass its tests (Q-UX-1). This does it as browsers do. An element that
 * is disabled cannot be blurred in jsdom: the focus goes to a helper element, whose removal leaves it on `body`.
 */
export function dropFocusOfDisabledElements(): void {
  new MutationObserver(() => {
    if (document.activeElement?.matches(':disabled') === true) {
      const helper = document.createElement('span');
      helper.tabIndex = -1;
      document.body.append(helper);
      helper.focus();
      helper.remove();
    }
  }).observe(document, { subtree: true, attributes: true, attributeFilter: ['disabled'] });
}
