import { fireEvent, render, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h, nextTick, ref } from 'vue';
import { ANNOUNCEMENT_DELAY_MS } from './announcer';
import { installUiKit } from './install';
import { dropIndex, moveItem, type OrderableTexts } from './orderable';
import UiOrderableList from './UiOrderableList.vue';

interface Entry {
  id: number;
  name: string;
}

const TEXTS: OrderableTexts = {
  handle: (name) => `Move ${name}`,
  moveUp: (name) => `Move ${name} up`,
  moveDown: (name) => `Move ${name} down`,
  instructions: 'Space picks up, arrows move, Space drops, Escape cancels.',
  picked: (name, position, count) => `${name} picked up, position ${position} of ${count}.`,
  moved: (name, position, count) => `${name}, position ${position} of ${count}.`,
  dropped: (name, position, count) => `${name} dropped at position ${position} of ${count}.`,
  cancelled: (name, position, count) => `${name} cancelled, position ${position} of ${count}.`,
};

const ROW_HEIGHT = 40;

/** jsdom has no PointerEvent: a mouse event with a pointer id stands in (what browsers send for mouse, pen, touch). */
if (typeof window.PointerEvent === 'undefined') {
  class TestPointerEvent extends MouseEvent {
    readonly pointerId: number;

    constructor(type: string, init: PointerEventInit = {}) {
      super(type, init);
      this.pointerId = init.pointerId ?? 0;
    }
  }
  window.PointerEvent = TestPointerEvent as unknown as typeof PointerEvent;
}

/** The list inside a page that applies each move, as a page does (optimistically). */
function renderList(options: { editable?: boolean; busy?: boolean; attributes?: Record<string, unknown> } = {}) {
  const items = ref<Entry[]>([{ id: 1, name: 'Alpha' }, { id: 2, name: 'Beta' }, { id: 3, name: 'Gamma' }]);
  const shown = ref(true);
  const moves: [number, number][] = [];
  const Page = defineComponent({
    setup() {
      return () => !shown.value ? h('p', 'gone') : h(UiOrderableList<Entry>, {
        items: items.value, itemKey: (item: Entry) => item.id, itemName: (item: Entry) => item.name, label: 'Keys',
        texts: TEXTS, editable: options.editable, busy: options.busy, ...options.attributes,
        onMove: (from: number, to: number) => {
          moves.push([from, to]);
          items.value = moveItem(items.value, from, to);
        },
      }, { item: ({ item }: { item: Entry }) => h('span', item.name) });
    },
  });
  render(Page, { global: { plugins: [{ install: installUiKit }] } });
  return { items, moves, shown, user: userEvent.setup() };
}

function shownOrder(): string[] {
  return within(screen.getByRole('list', { name: 'Keys' })).getAllByRole('listitem').map((item) => item.textContent);
}

function announcement(): string {
  return document.querySelector('[aria-live="assertive"]')?.textContent ?? '';
}

/** M1-W0 (3): an announcement is set a moment after the region was emptied (see shared/ui/announcer.ts). */
async function expectAnnounced(text: string): Promise<void> {
  await vi.waitFor(() => expect(announcement()).toBe(text));
}

/** Every content the live region takes from now on, in order. */
function recordAnnouncements(): string[] {
  const seen: string[] = [];
  const region = document.querySelector('[aria-live="assertive"]') as HTMLElement;
  new MutationObserver(() => seen.push(region.textContent)).observe(region,
    { subtree: true, childList: true, characterData: true });
  return seen;
}

const LIST_WIDTH = 300;

/** jsdom lays nothing out: each item gets a box of ROW_HEIGHT one below the other, the list the box around them. */
function layOut(): void {
  const list = screen.getByRole('list', { name: 'Keys' });
  const rows = within(list).getAllByRole('listitem');
  list.getBoundingClientRect = () => DOMRect.fromRect({ x: 0, y: 0, width: LIST_WIDTH,
    height: rows.length * ROW_HEIGHT });
  rows.forEach((item, index) => {
    item.getBoundingClientRect = () => DOMRect.fromRect({ x: 0, y: index * ROW_HEIGHT, width: 300, height: ROW_HEIGHT });
  });
}

/** Records the listeners added to `window`; `left()` names those not removed again. */
function watchWindowListeners() {
  const added = vi.spyOn(window, 'addEventListener');
  const removed = vi.spyOn(window, 'removeEventListener');
  return {
    left: () => added.mock.calls.filter(([type, listener]) => !removed.mock.calls
      .some(([removedType, removedListener]) => removedType === type && removedListener === listener))
      .map(([type]) => type),
    restore: () => {
      added.mockRestore();
      removed.mockRestore();
    },
  };
}

async function settleDom(): Promise<void> {
  await nextTick();
  await nextTick();
}

describe('orderable list (W22.2, shared)', () => {
  it('W22.2: shows the items in order with a handle and move buttons each; the ends cannot move further', () => {
    renderList();
    expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']);
    expect(screen.getByRole('button', { name: 'Move Alpha' })).toHaveAccessibleDescription(TEXTS.instructions);
    expect(screen.getByRole('button', { name: 'Move Alpha' })).toHaveAttribute('aria-pressed', 'false');
    expect(screen.getByRole('button', { name: 'Move Alpha up' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Move Gamma down' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Move Beta up' })).toBeEnabled();
  });

  it('W22.2: keyboard – Space picks up, arrows carry with announcements, Space puts down: one move event', async () => {
    const { user, moves } = renderList();
    const handle = screen.getByRole('button', { name: 'Move Alpha' });
    handle.focus();
    await user.keyboard(' ');
    await expectAnnounced('Alpha picked up, position 1 of 3.');
    expect(handle).toHaveAttribute('aria-pressed', 'true');
    await user.keyboard('{ArrowDown}');
    expect(shownOrder()).toEqual(['Beta', 'Alpha', 'Gamma']);
    await expectAnnounced('Alpha, position 2 of 3.');
    expect(screen.getByRole('button', { name: 'Move Alpha' })).toHaveFocus();
    await user.keyboard('{ArrowDown}');
    await expectAnnounced('Alpha, position 3 of 3.');
    const later = recordAnnouncements();
    await user.keyboard('{ArrowDown}');
    // M1-W0 (3): the end stops it; the same step again is announced again: the region is emptied, then set again
    await vi.waitFor(() => expect(later).toEqual(['', 'Alpha, position 3 of 3.']));
    await expectAnnounced('Alpha, position 3 of 3.');
    expect(moves).toEqual([]); // nothing is sent while carrying
    await user.keyboard('{Enter}');
    expect(moves).toEqual([[0, 2]]);
    expect(shownOrder()).toEqual(['Beta', 'Gamma', 'Alpha']);
    await expectAnnounced('Alpha dropped at position 3 of 3.');
    expect(screen.getByRole('button', { name: 'Move Alpha' })).toHaveFocus();
    expect(screen.getByRole('button', { name: 'Move Alpha' })).toHaveAttribute('aria-pressed', 'false');
  });

  it('W22.2: keyboard – Home and End carry to the ends; Escape puts the item back without a move', async () => {
    const { user, moves } = renderList();
    screen.getByRole('button', { name: 'Move Beta' }).focus();
    await user.keyboard(' {End}');
    expect(shownOrder()).toEqual(['Alpha', 'Gamma', 'Beta']);
    await user.keyboard('{Home}');
    expect(shownOrder()).toEqual(['Beta', 'Alpha', 'Gamma']);
    await user.keyboard('{Escape}');
    expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']);
    await expectAnnounced('Beta cancelled, position 2 of 3.');
    expect(moves).toEqual([]);
    expect(screen.getByRole('button', { name: 'Move Beta' })).toHaveFocus();
  });

  it('W22.2: keyboard – putting an item down where it was is no move; arrows without pick-up do nothing', async () => {
    const { user, moves } = renderList();
    screen.getByRole('button', { name: 'Move Beta' }).focus();
    await user.keyboard('{ArrowDown}');
    expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']);
    await user.keyboard(' {ArrowDown}{ArrowUp} ');
    expect(moves).toEqual([]);
    await expectAnnounced('Beta dropped at position 2 of 3.');
  });

  it('W22.2: leaving the handle while carrying cancels the move', async () => {
    const { user, moves } = renderList();
    screen.getByRole('button', { name: 'Move Alpha' }).focus();
    await user.keyboard(' {ArrowDown}');
    await user.tab();
    await vi.waitFor(() => expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']));
    await expectAnnounced('Alpha cancelled, position 1 of 3.');
    expect(moves).toEqual([]);
  });

  it('W22.2: the move buttons move one place, announce it and keep the focus on the moved item', async () => {
    const { user, moves } = renderList();
    await user.click(screen.getByRole('button', { name: 'Move Alpha down' }));
    expect(moves).toEqual([[0, 1]]);
    expect(shownOrder()).toEqual(['Beta', 'Alpha', 'Gamma']);
    await expectAnnounced('Alpha dropped at position 2 of 3.');
    expect(screen.getByRole('button', { name: 'Move Alpha down' })).toHaveFocus();
    await user.click(screen.getByRole('button', { name: 'Move Alpha down' }));
    // at the end "down" is disabled: the focus goes to the handle, never to the page
    expect(screen.getByRole('button', { name: 'Move Alpha' })).toHaveFocus();
    await user.click(screen.getByRole('button', { name: 'Move Alpha up' }));
    expect(moves).toEqual([[0, 1], [1, 2], [2, 1]]);
  });

  it('W22.2: pointer – dragging the handle shows the new order and moves on release', async () => {
    const { moves } = renderList();
    layOut();
    const handle = screen.getByRole('button', { name: 'Move Gamma' });
    await fireEvent.pointerDown(handle, { pointerId: 7, button: 0, clientY: 2.5 * ROW_HEIGHT });
    await expectAnnounced('Gamma picked up, position 3 of 3.');
    expect(handle).toHaveFocus();
    await fireEvent.pointerMove(window, { pointerId: 7, buttons: 1, clientY: 1.2 * ROW_HEIGHT });
    expect(shownOrder()).toEqual(['Alpha', 'Gamma', 'Beta']);
    await fireEvent.pointerMove(window, { pointerId: 8, buttons: 1, clientY: 0 }); // another pointer does not count
    expect(shownOrder()).toEqual(['Alpha', 'Gamma', 'Beta']);
    await fireEvent.pointerMove(window, { pointerId: 7, buttons: 1, clientY: 0.1 * ROW_HEIGHT });
    expect(shownOrder()).toEqual(['Gamma', 'Alpha', 'Beta']);
    expect(moves).toEqual([]);
    await fireEvent.pointerUp(window, { pointerId: 7, clientY: 0.1 * ROW_HEIGHT });
    expect(moves).toEqual([[2, 0]]);
    await expectAnnounced('Gamma dropped at position 1 of 3.');
  });

  it('W22.2: pointer – a cancelled pointer or Escape puts the item back; a secondary button does not drag', async () => {
    const { moves } = renderList();
    layOut();
    const handle = screen.getByRole('button', { name: 'Move Alpha' });
    await fireEvent.pointerDown(handle, { pointerId: 1, button: 2, clientY: 10 });
    expect(handle).toHaveAttribute('aria-pressed', 'false');
    await fireEvent.pointerDown(handle, { pointerId: 1, button: 0, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, clientY: 3 * ROW_HEIGHT });
    expect(shownOrder()).toEqual(['Beta', 'Gamma', 'Alpha']);
    await fireEvent.pointerCancel(window, { pointerId: 1 });
    expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']);
    await fireEvent.pointerDown(handle, { pointerId: 2, button: 0, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 2, buttons: 1, clientY: 3 * ROW_HEIGHT });
    await fireEvent.keyDown(window, { key: 'Escape' });
    expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']);
    await fireEvent.pointerUp(window, { pointerId: 2 });
    expect(moves).toEqual([]);
  });

  it('W22.2: while busy (a save runs) nothing can be moved', async () => {
    const { user, moves } = renderList({ busy: true });
    screen.getByRole('button', { name: 'Move Alpha' }).focus();
    await user.keyboard(' {ArrowDown} ');
    await user.click(screen.getByRole('button', { name: 'Move Alpha down' }));
    await fireEvent.pointerDown(screen.getByRole('button', { name: 'Move Alpha' }), { pointerId: 1, button: 0 });
    expect(moves).toEqual([]);
    expect(screen.getByRole('button', { name: 'Move Alpha down' })).toHaveAttribute('aria-disabled', 'true');
  });

  it('Q-SEC-7: without `editable` the list only shows the items', () => {
    renderList({ editable: false });
    expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']);
    expect(screen.queryByRole('button')).toBeNull();
  });

  it('N9: passes on only class, id, aria-* and data-*', () => {
    renderList({ attributes: { class: 'passed-class', 'data-passed': 'yes', title: 'stray' } });
    const passed = document.querySelector('[data-passed="yes"]');
    expect(passed).toHaveClass('passed-class');
    expect(document.querySelector('[title="stray"]')).toBeNull();
  });

  it('W22.2: pointer – a finished drag leaves nothing behind: later pointer events do nothing', async () => {
    const listeners = watchWindowListeners();
    const { moves } = renderList();
    layOut();
    await fireEvent.pointerDown(screen.getByRole('button', { name: 'Move Alpha' }),
      { pointerId: 4, button: 0, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 4, buttons: 1, clientY: 1.6 * ROW_HEIGHT });
    await fireEvent.pointerUp(window, { pointerId: 4, clientY: 1.6 * ROW_HEIGHT });
    expect(moves).toEqual([[0, 1]]);
    expect(listeners.left()).toEqual([]);
    await fireEvent.pointerMove(window, { pointerId: 4, buttons: 1, clientY: 3 * ROW_HEIGHT });
    await fireEvent.pointerUp(window, { pointerId: 4 });
    expect(shownOrder()).toEqual(['Beta', 'Alpha', 'Gamma']);
    expect(moves).toEqual([[0, 1]]);
    listeners.restore();
  });

  it('W22.2: pointer – another pointer during a drag (a second finger) neither moves, drops nor cancels it',
    async () => {
      const { moves } = renderList();
      layOut();
      const handle = screen.getByRole('button', { name: 'Move Alpha' });
      await fireEvent.pointerDown(handle, { pointerId: 1, button: 0, clientY: 10 });
      await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, clientY: 1.6 * ROW_HEIGHT });
      await fireEvent.pointerMove(window, { pointerId: 2, buttons: 1, clientY: 3 * ROW_HEIGHT });
      await fireEvent.pointerUp(window, { pointerId: 2 });
      await fireEvent.pointerCancel(window, { pointerId: 2 });
      await fireEvent.pointerMove(window, { pointerId: 2, buttons: 0, clientY: 0 });
      expect(shownOrder()).toEqual(['Beta', 'Alpha', 'Gamma']);
      expect(handle).toHaveAttribute('aria-pressed', 'true');
      expect(moves).toEqual([]);
      await fireEvent.pointerUp(window, { pointerId: 1, clientY: 1.6 * ROW_HEIGHT });
      expect(moves).toEqual([[0, 1]]);
    });

  it('W22.2: pointer – unmounting during a drag removes the listeners; nothing moves later', async () => {
    const listeners = watchWindowListeners();
    const { moves, shown } = renderList();
    layOut();
    await fireEvent.pointerDown(screen.getByRole('button', { name: 'Move Alpha' }),
      { pointerId: 5, button: 0, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 5, buttons: 1, clientY: 3 * ROW_HEIGHT });
    expect(listeners.left()).not.toEqual([]);
    shown.value = false;
    await settleDom();
    expect(listeners.left()).toEqual([]);
    await fireEvent.pointerUp(window, { pointerId: 5 });
    expect(moves).toEqual([]);
    listeners.restore();
  });

  it('W22.2: pointer – a release the page did not see (no button pressed any more) cancels the drag', async () => {
    const { moves } = renderList();
    layOut();
    await fireEvent.pointerDown(screen.getByRole('button', { name: 'Move Alpha' }),
      { pointerId: 1, button: 0, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, clientY: 3 * ROW_HEIGHT });
    expect(shownOrder()).toEqual(['Beta', 'Gamma', 'Alpha']);
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 0, clientY: 3 * ROW_HEIGHT });
    expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']);
    await expectAnnounced('Alpha cancelled, position 1 of 3.');
    await fireEvent.pointerUp(window, { pointerId: 1 });
    expect(moves).toEqual([]);
  });

  it('W22.2: pointer – the window losing the focus (Alt-Tab) cancels the drag', async () => {
    const { moves } = renderList();
    layOut();
    await fireEvent.pointerDown(screen.getByRole('button', { name: 'Move Gamma' }),
      { pointerId: 1, button: 0, clientY: 2.5 * ROW_HEIGHT });
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, clientY: 0 });
    expect(shownOrder()).toEqual(['Gamma', 'Alpha', 'Beta']);
    await fireEvent.blur(window);
    expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']);
    await expectAnnounced('Gamma cancelled, position 3 of 3.');
    await fireEvent.pointerUp(window, { pointerId: 1 });
    expect(moves).toEqual([]);
  });

  it('W22.2: pointer – after scrolling the target follows the list under the pointer', async () => {
    const { moves } = renderList();
    layOut();
    const list = screen.getByRole('list', { name: 'Keys' });
    let top = 0;
    list.getBoundingClientRect = () => DOMRect.fromRect({ x: 0, y: top, width: 300, height: 3 * ROW_HEIGHT });
    within(list).getAllByRole('listitem').forEach((item, index) => {
      item.getBoundingClientRect = () => DOMRect.fromRect({ x: 0, y: top + index * ROW_HEIGHT, width: 300,
        height: ROW_HEIGHT });
    });
    await fireEvent.pointerDown(screen.getByRole('button', { name: 'Move Alpha' }),
      { pointerId: 1, button: 0, clientY: 10 });
    // the page scrolls by two and a half rows under the pointer standing still at 10 px: it is below Gamma's middle now
    top = -2.5 * ROW_HEIGHT;
    await fireEvent.scroll(window);
    expect(shownOrder()).toEqual(['Beta', 'Gamma', 'Alpha']);
    // a move after scrolling measures from where the list is now
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, clientY: -0.5 * ROW_HEIGHT });
    expect(shownOrder()).toEqual(['Beta', 'Alpha', 'Gamma']);
    await fireEvent.pointerUp(window, { pointerId: 1, clientY: -0.5 * ROW_HEIGHT });
    expect(moves).toEqual([[0, 1]]);
  });

  it('W22.2: items changing during a drag (a reload) cancel it: nothing moves at the old place', async () => {
    const { moves, items } = renderList();
    layOut();
    const handle = screen.getByRole('button', { name: 'Move Alpha' });
    await fireEvent.pointerDown(handle, { pointerId: 1, button: 0, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, clientY: 3 * ROW_HEIGHT });
    items.value = [{ id: 3, name: 'Gamma' }, { id: 1, name: 'Alpha' }, { id: 4, name: 'Delta' }];
    await settleDom();
    expect(shownOrder()).toEqual(['Gamma', 'Alpha', 'Delta']);
    await expectAnnounced('Alpha cancelled, position 2 of 3.');
    await fireEvent.pointerUp(window, { pointerId: 1 });
    expect(moves).toEqual([]);
  });

  it('W22.2: items changing while an item is carried by keyboard cancel the carry', async () => {
    const { user, moves, items } = renderList();
    screen.getByRole('button', { name: 'Move Beta' }).focus();
    await user.keyboard(' {ArrowDown}');
    expect(shownOrder()).toEqual(['Alpha', 'Gamma', 'Beta']);
    items.value = [{ id: 2, name: 'Beta' }, { id: 3, name: 'Gamma' }];
    await settleDom();
    expect(shownOrder()).toEqual(['Beta', 'Gamma']);
    expect(screen.getByRole('button', { name: 'Move Beta' })).toHaveAttribute('aria-pressed', 'false');
    await expectAnnounced('Beta cancelled, position 1 of 2.');
    expect(moves).toEqual([]);
    // an item that is gone is not announced
    screen.getByRole('button', { name: 'Move Gamma' }).focus();
    await user.keyboard(' ');
    items.value = [{ id: 2, name: 'Beta' }];
    await settleDom();
    await expectAnnounced('Gamma picked up, position 2 of 2.');
    await new Promise((resolve) => setTimeout(resolve, 2 * ANNOUNCEMENT_DELAY_MS));
    expect(announcement()).toBe('Gamma picked up, position 2 of 2.');
    expect(moves).toEqual([]);
  });

  it.each([
    ['down', 'Tab', '{ArrowDown}', 'Move Beta up'],
    ['up', 'Tab', '{ArrowUp}', 'Move Beta up'],
    ['down', 'Shift+Tab', '{ArrowDown}', 'Move Alpha down'],
    ['up', 'Shift+Tab', '{ArrowUp}', 'Move Alpha down'],
  ])('W22.2: carried %s, %s cancels the move and focuses the control beside the handle at its own place',
    async (_direction, _key, arrow, focused) => {
      const { user, moves } = renderList();
      screen.getByRole('button', { name: 'Move Beta' }).focus();
      await user.keyboard(` ${arrow}`);
      await user.tab({ shift: _key === 'Shift+Tab' });
      await vi.waitFor(() => expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']));
      await vi.waitFor(() => expect(document.activeElement).toBe(screen.getByRole('button', { name: focused })));
      await expectAnnounced('Beta cancelled, position 2 of 3.');
      expect(moves).toEqual([]);
    });

  it('W22.2: Shift+Tab with nothing before the handle leaves the focus on the handle, never on the page', async () => {
    const { user } = renderList();
    screen.getByRole('button', { name: 'Move Alpha' }).focus();
    await user.keyboard(' {ArrowDown}');
    await user.tab({ shift: true });
    await vi.waitFor(() => expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']));
    await vi.waitFor(() => expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Move Alpha' })));
  });

  it('W22.2: pointer – a release near the list counts (one row above or below), farther away it cancels', async () => {
    const { moves } = renderList();
    layOut();
    const below = 3 * ROW_HEIGHT + 0.5 * ROW_HEIGHT;
    await fireEvent.pointerDown(screen.getByRole('button', { name: 'Move Alpha' }),
      { pointerId: 1, button: 0, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, clientY: below });
    expect(shownOrder()).toEqual(['Beta', 'Gamma', 'Alpha']);
    await fireEvent.pointerUp(window, { pointerId: 1, clientY: below });
    expect(moves).toEqual([[0, 2]]);

    await fireEvent.pointerDown(screen.getByRole('button', { name: 'Move Alpha' }),
      { pointerId: 2, button: 0, clientY: 2.5 * ROW_HEIGHT });
    await fireEvent.pointerUp(window, { pointerId: 2, clientY: -0.5 * ROW_HEIGHT });
    expect(moves).toEqual([[0, 2], [2, 0]]);
  });

  it.each([
    ['far below', { clientX: 10, clientY: 5 * ROW_HEIGHT }],
    ['far above', { clientX: 10, clientY: -2 * ROW_HEIGHT }],
    ['beside it', { clientX: LIST_WIDTH + 40, clientY: ROW_HEIGHT }],
  ])('W22.2: pointer – %s the list the preview shows the original order and a release cancels', async (_where,
    position) => {
    const { moves } = renderList();
    layOut();
    await fireEvent.pointerDown(screen.getByRole('button', { name: 'Move Alpha' }),
      { pointerId: 1, button: 0, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, clientY: 2.6 * ROW_HEIGHT });
    expect(shownOrder()).toEqual(['Beta', 'Gamma', 'Alpha']);
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, ...position });
    expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']);
    await fireEvent.pointerUp(window, { pointerId: 1, ...position });
    expect(moves).toEqual([]);
    await expectAnnounced('Alpha cancelled, position 1 of 3.');
  });

  it.each([
    ['8 px beside the list counts', LIST_WIDTH + 8, [[0, 1]]],
    ['8 px before the list counts', -8, [[0, 1]]],
    ['24 px beside the list cancels', LIST_WIDTH + 24, []],
  ])('W22.2: pointer – a release %s (margin 16 px)', async (_where, clientX, expected) => {
    const { moves } = renderList();
    layOut();
    await fireEvent.pointerDown(screen.getByRole('button', { name: 'Move Alpha' }),
      { pointerId: 1, button: 0, clientX: 10, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, clientX, clientY: 1.6 * ROW_HEIGHT });
    await fireEvent.pointerUp(window, { pointerId: 1, clientX, clientY: 1.6 * ROW_HEIGHT });
    expect(moves).toEqual(expected);
  });

  it('W22.2: pointer – coming back to the list after leaving it carries the item again', async () => {
    const { moves } = renderList();
    layOut();
    await fireEvent.pointerDown(screen.getByRole('button', { name: 'Move Alpha' }),
      { pointerId: 1, button: 0, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, clientX: 10, clientY: 6 * ROW_HEIGHT });
    await fireEvent.pointerMove(window, { pointerId: 1, buttons: 1, clientX: 10, clientY: 1.6 * ROW_HEIGHT });
    expect(shownOrder()).toEqual(['Beta', 'Alpha', 'Gamma']);
    await fireEvent.pointerUp(window, { pointerId: 1, clientX: 10, clientY: 1.6 * ROW_HEIGHT });
    expect(moves).toEqual([[0, 1]]);
  });

  it('moveItem and dropIndex: copy with one item moved; the target counts the other middles above the pointer', () => {
    expect(moveItem(['a', 'b', 'c'], 0, 2)).toEqual(['b', 'c', 'a']);
    expect(moveItem(['a', 'b', 'c'], 2, 0)).toEqual(['c', 'a', 'b']);
    expect(moveItem(['a', 'b'], 5, 0)).toEqual(['a', 'b']);
    expect(dropIndex([20, 60, 100], 0, 70)).toBe(1);
    expect(dropIndex([20, 60, 100], 2, 10)).toBe(0);
    expect(dropIndex([20, 60, 100], 1, 500)).toBe(2);
  });
});

