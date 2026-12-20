import { fireEvent, render, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h, ref } from 'vue';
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
  const moves: [number, number][] = [];
  const Page = defineComponent({
    setup() {
      return () => h(UiOrderableList<Entry>, {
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
  return { items, moves, user: userEvent.setup() };
}

function shownOrder(): string[] {
  return within(screen.getByRole('list', { name: 'Keys' })).getAllByRole('listitem').map((item) => item.textContent);
}

function announcement(): string {
  return document.querySelector('[aria-live="assertive"]')?.textContent ?? '';
}

/** jsdom lays nothing out: each item gets a box of ROW_HEIGHT one below the other. */
function layOut(): void {
  within(screen.getByRole('list', { name: 'Keys' })).getAllByRole('listitem').forEach((item, index) => {
    item.getBoundingClientRect = () => DOMRect.fromRect({ x: 0, y: index * ROW_HEIGHT, width: 300, height: ROW_HEIGHT });
  });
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
    expect(announcement()).toBe('Alpha picked up, position 1 of 3.');
    expect(handle).toHaveAttribute('aria-pressed', 'true');
    await user.keyboard('{ArrowDown}');
    expect(shownOrder()).toEqual(['Beta', 'Alpha', 'Gamma']);
    expect(announcement()).toBe('Alpha, position 2 of 3.');
    expect(screen.getByRole('button', { name: 'Move Alpha' })).toHaveFocus();
    await user.keyboard('{ArrowDown}{ArrowDown}');
    expect(announcement()).toBe('Alpha, position 3 of 3.'); // the end stops it
    expect(moves).toEqual([]); // nothing is sent while carrying
    await user.keyboard('{Enter}');
    expect(moves).toEqual([[0, 2]]);
    expect(shownOrder()).toEqual(['Beta', 'Gamma', 'Alpha']);
    expect(announcement()).toBe('Alpha dropped at position 3 of 3.');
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
    expect(announcement()).toBe('Beta cancelled, position 2 of 3.');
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
    expect(announcement()).toBe('Beta dropped at position 2 of 3.');
  });

  it('W22.2: leaving the handle while carrying cancels the move', async () => {
    const { user, moves } = renderList();
    screen.getByRole('button', { name: 'Move Alpha' }).focus();
    await user.keyboard(' {ArrowDown}');
    await user.tab();
    await vi.waitFor(() => expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']));
    expect(announcement()).toBe('Alpha cancelled, position 1 of 3.');
    expect(moves).toEqual([]);
  });

  it('W22.2: the move buttons move one place, announce it and keep the focus on the moved item', async () => {
    const { user, moves } = renderList();
    await user.click(screen.getByRole('button', { name: 'Move Alpha down' }));
    expect(moves).toEqual([[0, 1]]);
    expect(shownOrder()).toEqual(['Beta', 'Alpha', 'Gamma']);
    expect(announcement()).toBe('Alpha dropped at position 2 of 3.');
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
    expect(announcement()).toBe('Gamma picked up, position 3 of 3.');
    expect(handle).toHaveFocus();
    await fireEvent.pointerMove(window, { pointerId: 7, clientY: 1.2 * ROW_HEIGHT });
    expect(shownOrder()).toEqual(['Alpha', 'Gamma', 'Beta']);
    await fireEvent.pointerMove(window, { pointerId: 8, clientY: 0 }); // another pointer does not count
    expect(shownOrder()).toEqual(['Alpha', 'Gamma', 'Beta']);
    await fireEvent.pointerMove(window, { pointerId: 7, clientY: 0.1 * ROW_HEIGHT });
    expect(shownOrder()).toEqual(['Gamma', 'Alpha', 'Beta']);
    expect(moves).toEqual([]);
    await fireEvent.pointerUp(window, { pointerId: 7, clientY: 0.1 * ROW_HEIGHT });
    expect(moves).toEqual([[2, 0]]);
    expect(announcement()).toBe('Gamma dropped at position 1 of 3.');
  });

  it('W22.2: pointer – a cancelled pointer or Escape puts the item back; a secondary button does not drag', async () => {
    const { moves } = renderList();
    layOut();
    const handle = screen.getByRole('button', { name: 'Move Alpha' });
    await fireEvent.pointerDown(handle, { pointerId: 1, button: 2, clientY: 10 });
    expect(handle).toHaveAttribute('aria-pressed', 'false');
    await fireEvent.pointerDown(handle, { pointerId: 1, button: 0, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 1, clientY: 3 * ROW_HEIGHT });
    expect(shownOrder()).toEqual(['Beta', 'Gamma', 'Alpha']);
    await fireEvent.pointerCancel(window, { pointerId: 1 });
    expect(shownOrder()).toEqual(['Alpha', 'Beta', 'Gamma']);
    await fireEvent.pointerDown(handle, { pointerId: 2, button: 0, clientY: 10 });
    await fireEvent.pointerMove(window, { pointerId: 2, clientY: 3 * ROW_HEIGHT });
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

  it('moveItem and dropIndex: copy with one item moved; the target counts the other middles above the pointer', () => {
    expect(moveItem(['a', 'b', 'c'], 0, 2)).toEqual(['b', 'c', 'a']);
    expect(moveItem(['a', 'b', 'c'], 2, 0)).toEqual(['c', 'a', 'b']);
    expect(moveItem(['a', 'b'], 5, 0)).toEqual(['a', 'b']);
    expect(dropIndex([20, 60, 100], 0, 70)).toBe(1);
    expect(dropIndex([20, 60, 100], 2, 10)).toBe(0);
    expect(dropIndex([20, 60, 100], 1, 500)).toBe(2);
  });
});

