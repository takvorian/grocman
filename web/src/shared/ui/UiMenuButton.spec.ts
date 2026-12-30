import { cleanup, render, screen, within } from '@testing-library/vue';
import { settle } from '@/test/app';
import { attributeSet } from '@/test/events';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import { installUiKit } from './install';
import type { MenuEntry } from './menu';
import UiMenuButton from './UiMenuButton.vue';

/** A click with the focus it brings, at once: the menu's module arrives only after the test goes on. */
function press(name: string): void {
  const button = screen.getByRole('button', { name });
  button.focus();
  button.click();
}

/** Opening and choosing are tested through the pages that use it (keys, lists); here only what it adds. */
function renderMenu(disabled: boolean, stubs: Record<string, boolean> = {}) {
  const select = vi.fn();
  const entries: MenuEntry[] = [{ kind: 'action', id: 'edit', label: 'Edit', select }];
  const { rerender } = render(UiMenuButton, { props: { id: 'menu', label: 'Actions', entries, disabled },
    global: { plugins: [{ install: installUiKit }], stubs } });
  return { select, rerender, user: userEvent.setup() };
}

describe('menu button (W00.6, shared)', () => {
  it('W00.6: disabled, the button says so and opens nothing', async () => {
    const { user } = renderMenu(true);
    const button = screen.getByRole('button', { name: 'Actions' });
    expect(button).toBeDisabled();
    await user.click(button);
    expect(screen.queryByRole('menu')).toBeNull();
    expect(button).toHaveAttribute('aria-expanded', 'false');
  });

  it('M1-W0b (C3) W00.6: a click before the menu has loaded opens it once it is there; a second click takes it back',
    async () => {
      const { user } = renderMenu(false); // a new instance: its menu is loaded asynchronously, also from the cache
      const button = screen.getByRole('button', { name: 'Actions' });
      button.click();
      expect(document.querySelector('.p-menu')).toBeNull();
      expect(await screen.findByRole('menuitem', { name: 'Edit' })).toBeInTheDocument();
      await user.keyboard('{Escape}');
      cleanup();

      renderMenu(false);
      const again = screen.getByRole('button', { name: 'Actions' });
      again.click();
      again.click();
      await settle();
      expect(screen.queryByRole('menuitem')).toBeNull();
      await user.click(again); // loaded now: an ordinary click
      expect(await screen.findByRole('menuitem', { name: 'Edit' })).toBeInTheDocument();
    });

  it('W00.6: enabled by default', () => {
    renderMenu(false);
    expect(screen.getByRole('button', { name: 'Actions' })).toBeEnabled();
  });

  it('M1-W0b (C3) W00.6, Q-UX-1: a remembered click opens nothing once the user has moved on, and takes no focus',
    async () => {
      const { user } = renderMenu(false);
      const field = document.createElement('input');
      document.body.append(field);
      press('Actions');
      field.focus();
      await settle();
      await user.keyboard('anna');
      expect(screen.queryByRole('menuitem')).toBeNull();
      expect(field).toHaveFocus();
      expect(field).toHaveValue('anna');
      field.remove();
    });

  it('M1-W0b (C3) W00.6: with the focus still on the button a remembered click opens the menu; of two buttons the last',
    async () => {
      const entries: MenuEntry[] = [{ kind: 'action', id: 'edit', label: 'Edit', select: vi.fn() }];
      render(defineComponent(() => () => ['A', 'B'].map((name) => h(UiMenuButton, { id: `menu-${name}`, label: name,
        entries }))), { global: { plugins: [{ install: installUiKit }] } });
      press('A');
      press('B');
      const item = await screen.findByRole('menuitem', { name: 'Edit' }); // the only one
      expect(document.getElementById('menu-B')).toContainElement(item);
    });

  it('M1-W0b (C3) W00.6: a button disabled while its click waits opens nothing', async () => {
    const { rerender } = renderMenu(false);
    const button = screen.getByRole('button', { name: 'Actions' });
    button.click();
    await rerender({ disabled: true });
    await settle();
    expect(document.querySelector('.p-menu')).toBeNull();
    expect(button).toHaveAttribute('aria-expanded', 'false');
  });

  it('Q-UX-1, W03.7, W00.9: a heading is a group with its name, which owns exactly the actions below it; the keys pass it by', async () => {
    const action = (id: string, label: string) => ({ kind: 'action' as const, id, label, select: vi.fn() });
    const [cook, note] = [action('cook', 'Cook'), action('note', 'Note')];
    const entries: MenuEntry[] = [action('edit', 'Edit'), { kind: 'group', id: 'state', label: 'Change state', actions: [action('slice', 'Slice'), cook] },
      { kind: 'separator', id: 'line' }, { kind: 'group', id: 'details', label: 'Change details', actions: [note] }];
    render(UiMenuButton, { props: { id: 'menu', label: 'Actions', entries }, global: { plugins: [{ install: installUiKit }],
      stubs: { transition: false } } }); // with the real transition: the menu takes the focus
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: 'Actions' }));
    const menu = await screen.findByRole('menu');
    const groups = within(menu).getAllByRole('group').map((group) => [group.getAttribute('aria-label'), group.textContent.trim(),
      (group.getAttribute('aria-owns') ?? '').split(' ').map((id) => document.getElementById(id))]);
    const item = (name: string) => within(menu).getByRole('menuitem', { name });
    expect(groups).toEqual([['Change state', 'Change state', [item('Slice'), item('Cook')]], ['Change details', 'Change details', [item('Note')]]]);
    expect(within(menu).getAllByRole('menuitem')).toHaveLength(4);
    await user.keyboard('{ArrowDown}{ArrowDown}{ArrowDown}');
    expect(menu).toHaveAttribute('aria-activedescendant', item('Cook').id);
    await user.keyboard('{ArrowDown}{Enter}');
    expect(note.select).toHaveBeenCalledOnce();
    expect(cook.select).not.toHaveBeenCalled();
  });

  it('M1-W0b (N8) W00.6, Q-UX-1: closed by a press on nothing, the menu gives the focus back to its button', async () => {
    renderMenu(false, { transition: false }); // with the real transition: the menu reports that it closes
    const user = userEvent.setup();
    const button = screen.getByRole('button', { name: 'Actions' });
    await user.click(button);
    await screen.findByRole('menuitem', { name: 'Edit' });
    await attributeSet(button, 'aria-expanded', 'true');
    await user.click(document.body);
    await attributeSet(button, 'aria-expanded', 'false');
    expect(button).toHaveFocus();
  });
});
