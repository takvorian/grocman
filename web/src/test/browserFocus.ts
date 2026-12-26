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

/**
 * Browsers take the focus from an element that is moved or removed, and tell it so (`blur`, `focusout`) while it is
 * still in its place; jsdom says nothing. Until the returned function is called, moving a row does it as browsers do.
 */
export function dropFocusOfMovedElements(): () => void {
  const { insertBefore, removeChild } = Node.prototype;
  const drop = (node: Node): void => {
    if (node.isConnected && node.contains(document.activeElement)) {
      (document.activeElement as HTMLElement).blur();
    }
  };
  Node.prototype.insertBefore = function <T extends Node>(this: Node, node: T, before: Node | null): T {
    drop(node);
    return insertBefore.call(this, node, before) as T;
  };
  Node.prototype.removeChild = function <T extends Node>(this: Node, node: T): T {
    drop(node);
    return removeChild.call(this, node) as T;
  };
  return () => Object.assign(Node.prototype, { insertBefore, removeChild });
}
