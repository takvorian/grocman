/**
 * The texts of an orderable list (`UiOrderableList`), built by the page with `t(…)`: the component has none of its
 * own. `name` is the name of the item (`itemName`), `position` counts from 1, `count` is the number of items.
 */
export interface OrderableTexts {
  /** Accessible name of the drag handle of an item: "Move “{name}”". */
  handle: (name: string) => string;
  /** Accessible names of the buttons that move an item one place up or down. */
  moveUp: (name: string) => string;
  moveDown: (name: string) => string;
  /** Read with every handle: how to move with the keyboard (Space, arrow keys, Space, Escape). */
  instructions: string;
  /** Announced when an item is picked up (keyboard or pointer). */
  picked: (name: string, position: number, count: number) => string;
  /** Announced at each step while it is carried with the arrow keys. */
  moved: (name: string, position: number, count: number) => string;
  /** Announced when it is put down (also after a move up or down). */
  dropped: (name: string, position: number, count: number) => string;
  /** Announced when the move is cancelled (Escape, focus left); `position` is where it is back. */
  cancelled: (name: string, position: number, count: number) => string;
}

/** A copy of the items with the one at `from` moved to `to` (indexes of the list before the move). */
export function moveItem<Item>(items: readonly Item[], from: number, to: number): Item[] {
  const result = [...items];
  const [moved] = result.splice(from, 1);
  if (moved === undefined) {
    return [...items];
  }
  result.splice(Math.max(0, Math.min(to, result.length)), 0, moved);
  return result;
}

/**
 * Where an item dragged by a pointer belongs: the number of the other items whose middle (as laid out when the drag
 * began, measured from the top of the list) is above the pointer (`pointerY`, from the top of the list as well).
 * Measured once at the start, so the preview moving the items does not move the targets.
 */
export function dropIndex(middles: readonly number[], from: number, pointerY: number): number {
  return middles.filter((middle, index) => index !== from && middle < pointerY).length;
}
